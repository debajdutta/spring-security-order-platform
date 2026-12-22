package io.github.debajdutta.gateway.bff;

import java.net.URI;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpHeaders;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcReactiveOAuth2UserService;
import org.springframework.security.oauth2.client.oidc.web.server.logout.OidcClientInitiatedServerLogoutSuccessHandler;
import org.springframework.security.oauth2.client.registration.ReactiveClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestCustomizers;
import org.springframework.security.oauth2.client.web.server.DefaultServerOAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.client.web.server.ServerOAuth2AuthorizedClientRepository;
import org.springframework.security.oauth2.client.web.server.WebSessionServerOAuth2AuthorizedClientRepository;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.web.server.authentication.logout.WebSessionServerLogoutHandler;
import org.springframework.security.web.server.csrf.CookieServerCsrfTokenRepository;
import org.springframework.security.web.server.csrf.CsrfWebFilter;
import org.springframework.security.web.server.csrf.ServerCsrfTokenRequestAttributeHandler;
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
 *   POST /logout                      (with X-XSRF-TOKEN) ends the gateway session, then redirects to Entra's
 *                                     end_session_endpoint (OIDC RP-Initiated Logout), which ends the Entra
 *                                     session and sends the browser to /signed-out
 *   GET /signed-out                   fixed page ({@link SignedOutPage})
 * </pre>
 * Who may do what is still decided by order-service, which validates every token; the gateway authorizes nothing
 * itself ({@code permitAll}).
 * <p>
 * <b>CSRF</b> (design decision D3): a request authenticated by the session cookie can be forged from another site,
 * because the browser sends the cookie by itself; state-changing requests without their own {@code Authorization}
 * header therefore need a CSRF token. A request that carries its own bearer token can't be forged that way (no
 * browser adds that header by itself, and a foreign page can't set it cross-site without CORS, which the gateway
 * never allows), so it's exempt, and the session isn't used for it.
 * <p>
 * The CSRF token is a cookie {@code XSRF-TOKEN} that the browser app reads (so not HttpOnly) and sends back in the
 * {@code X-XSRF-TOKEN} header: Angular's built-in convention. A foreign site can't read the cookie, so it can't send
 * the header. {@link CsrfCookieFilter} makes sure the cookie is set on every answer.
 * <p>
 * <b>Never CORS.</b> Nothing here allows cross-origin requests (no {@code CorsConfigurationSource}, no gateway
 * {@code globalcors}); the browser app is served from the same origin. D3 depends on this: with a permissive CORS
 * setup a foreign page could send a request with its own headers and read the answer.
 * <p>
 * API calls without a session aren't redirected to a sign-in page (an XHR can't follow a sign-in; it would get
 * Entra's HTML as "data"): the gateway authorizes nothing itself, so the call goes on and order-service answers 401.
 * The app starts sign-in on purpose by navigating to {@code /oauth2/authorization/entra}.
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
				.csrf(csrf -> csrf
						.requireCsrfProtectionMatcher(SESSION_REQUESTS)
						.csrfTokenRepository(csrfCookie())
						// Plain token: the app sends back exactly the cookie's value. Spring's default (XOR-masked,
						// a fresh value per answer) protects tokens written into compressed HTML bodies against
						// BREACH; this token is only ever in a cookie and a request header, never in a body.
						.csrfTokenRequestHandler(new ServerCsrfTokenRequestAttributeHandler()))
				.logout(logout -> logout
						// POST /logout (default URL); the CSRF check above applies: a forged logout from another site
						// is refused. Handlers in order: log line, security context cleared (Spring's default), the
						// whole session invalidated (with the tokens in it: Spring's default keeps the session),
						// CSRF cookie cleared (added by the CSRF configuration).
						.logoutHandler(handlers -> {
							handlers.add(0, new SignInHandlers.SignedOut());
							handlers.add(new WebSessionServerLogoutHandler());
						})
						.logoutSuccessHandler(endEntraSession(registrations)))
				.httpBasic(ServerHttpSecurity.HttpBasicSpec::disable)
				.formLogin(ServerHttpSecurity.FormLoginSpec::disable)
				.build();
	}

	/**
	 * {@code XSRF-TOKEN}, readable by the app's JavaScript, {@code SameSite=Strict} (only ever needed by same-site
	 * requests), path {@code /}. {@code Secure} is set automatically when the request came over HTTPS.
	 */
	private static CookieServerCsrfTokenRepository csrfCookie() {
		CookieServerCsrfTokenRepository repository = CookieServerCsrfTokenRepository.withHttpOnlyFalse();
		repository.setCookiePath("/");
		repository.setCookieCustomizer(cookie -> cookie.sameSite("Strict"));
		return repository;
	}

	/**
	 * After the gateway session is gone, end the Entra session too (OIDC RP-Initiated Logout): redirect to Entra's
	 * {@code end_session_endpoint} with {@code id_token_hint} (which session) and {@code post_logout_redirect_uri}
	 * (must be registered for the app: infra/entra). Without an Entra session to end: straight to the page.
	 */
	private static OidcClientInitiatedServerLogoutSuccessHandler endEntraSession(
			ReactiveClientRegistrationRepository registrations) {
		OidcClientInitiatedServerLogoutSuccessHandler handler = new OidcClientInitiatedServerLogoutSuccessHandler(
				registrations);
		handler.setPostLogoutRedirectUri("{baseUrl}" + SignedOutPage.PATH);
		handler.setLogoutSuccessUrl(URI.create(SignedOutPage.PATH));
		return handler;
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
