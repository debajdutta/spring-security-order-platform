package io.github.debajdutta.gateway.bff;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpHeaders;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcReactiveOAuth2UserService;
import org.springframework.security.oauth2.client.registration.ReactiveClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestCustomizers;
import org.springframework.security.oauth2.client.web.server.DefaultServerOAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.client.web.server.ServerOAuth2AuthorizedClientRepository;
import org.springframework.security.oauth2.client.web.server.WebSessionServerOAuth2AuthorizedClientRepository;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.web.server.csrf.CsrfWebFilter;
import org.springframework.security.web.server.util.matcher.ServerWebExchangeMatcher;

/**
 * Profile {@code entra}: the gateway as a Backend for Frontend. The browser signs in here (OpenID Connect
 * Authorization Code flow with Entra, the gateway as a confidential client); the tokens stay in the gateway's server
 * session and the browser only holds the session cookie. For API calls the gateway adds the session's access token
 * ({@link SessionTokenRelayGatewayFilterFactory}).
 * <pre>
 *   GET /oauth2/authorization/entra   starts the sign-in: redirect to Entra with state, nonce and PKCE (S256)
 *   GET /login/oauth2/code/entra      Entra's redirect back: code exchanged (client assertion, PKCE verifier),
 *                                     ID token checked, new session ID, redirect to /api/v1/me
 * </pre>
 * Who may do what is still decided by order-service, which validates every token; the gateway authorizes nothing
 * itself ({@code permitAll}).
 * <p>
 * <b>CSRF</b> (design decision D3): a request authenticated by the session cookie can be forged from another site,
 * because the browser sends the cookie by itself; state-changing requests without their own {@code Authorization}
 * header therefore need a CSRF token. A request that carries its own bearer token can't be forged that way (no
 * browser adds that header by itself, and a foreign page can't set it cross-site without CORS, which the gateway
 * never allows), so it's exempt, and the session isn't used for it. The token is kept in the session for now; the
 * cookie form the Angular app needs comes with the BFF hardening step.
 * <p>
 * Not here yet: logout (with Entra's end-session endpoint), the CSRF cookie, 401 instead of redirects for API calls,
 * cookie flags and session timeout.
 */
@Configuration(proxyBeanMethods = false)
@Profile("entra")
class BffSecurityConfig {

	/** State-changing requests (POST, PUT, PATCH, DELETE) that rely on the session, not on their own bearer token. */
	static final ServerWebExchangeMatcher SESSION_REQUESTS = exchange ->
			exchange.getRequest().getHeaders().getFirst(HttpHeaders.AUTHORIZATION) != null
					? ServerWebExchangeMatcher.MatchResult.notMatch()
					: CsrfWebFilter.DEFAULT_CSRF_MATCHER.matches(exchange);

	@Bean
	SecurityWebFilterChain bffSecurity(ServerHttpSecurity http, ReactiveClientRegistrationRepository registrations) {
		// PKCE (RFC 7636, RFC 9700 2.1.1) also for this confidential client: Spring Security adds it by itself only
		// for public clients
		DefaultServerOAuth2AuthorizationRequestResolver authorizationRequests =
				new DefaultServerOAuth2AuthorizationRequestResolver(registrations);
		authorizationRequests.setAuthorizationRequestCustomizer(OAuth2AuthorizationRequestCustomizers.withPkce());

		return http
				.authorizeExchange(exchanges -> exchanges.anyExchange().permitAll())
				.oauth2Login(login -> login
						.authorizationRequestResolver(authorizationRequests)
						.authenticationSuccessHandler(new SignInHandlers.Success())
						.authenticationFailureHandler(new SignInHandlers.Failure()))
				.csrf(csrf -> csrf.requireCsrfProtectionMatcher(SESSION_REQUESTS))
				.httpBasic(ServerHttpSecurity.HttpBasicSpec::disable)
				.formLogin(ServerHttpSecurity.FormLoginSpec::disable)
				.logout(ServerHttpSecurity.LogoutSpec::disable)
				.build();
	}

	/**
	 * The tokens live in the user's server session and end with it. (Spring Boot's default keeps them in an in-memory
	 * store keyed by the user's name: shared by all sessions of one user and kept after a session ends.)
	 */
	@Bean
	ServerOAuth2AuthorizedClientRepository authorizedClients() {
		return new WebSessionServerOAuth2AuthorizedClientRepository();
	}

	/**
	 * The user's details come from the ID token only. Entra's UserInfo endpoint belongs to Microsoft Graph and would
	 * need a Graph access token; the access token the gateway holds is for order-service ({@code aud} = the API),
	 * so calling UserInfo with it would fail.
	 */
	@Bean
	OidcReactiveOAuth2UserService oidcUserService() {
		OidcReactiveOAuth2UserService service = new OidcReactiveOAuth2UserService();
		service.setRetrieveUserInfo(request -> false);
		return service;
	}
}
