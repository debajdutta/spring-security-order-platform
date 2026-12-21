package io.github.debajdutta.inventoryservice.security;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authorization.AuthorityAuthorizationManager;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.authorization.AuthorizationManagers;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtDecoders;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.SupplierJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;

/**
 * inventory-service is an OAuth2 <b>resource server</b> for one caller kind: other services acting as themselves
 * (Client Credentials). It trusts one issuer, our auth-server, and only tokens issued <b>for it</b>.
 * <p>
 * For every request with {@code Authorization: Bearer <token>} ({@link #jwtDecoder}):
 * <ol>
 *   <li>the signature is checked with the auth-server's public keys (JWKS, found through its discovery document on the
 *       first token and cached: the service starts even when the auth-server is down);</li>
 *   <li>{@code iss} must be the auth-server, {@code exp}/{@code nbf} must be valid;</li>
 *   <li>{@code aud} must contain {@code inventory-service} ({@link #tokenValidator}). Without this check every token
 *       the auth-server signs would work here, including a user's token meant for order-service: the "token for one
 *       API replayed against another" problem (RFC 9068 section 4, confused deputy).</li>
 * </ol>
 * Before the token, the caller's TLS client certificate: the handshake accepts only certificates from our CA
 * ({@code server.ssl.client-auth=need}), and {@link ClientCertificateFilter} lets only the workloads in
 * {@code app.mtls.allowed-workloads} through (403 otherwise). The certificate says which workload is calling, the
 * token what it may do.
 * <p>
 * Then the access rules (first match wins), with rights from {@link InventoryTokenAuthorities}:
 * <pre>
 *   /actuator/health          no token needed (probes; the client certificate is still required)
 *   /error                    public, so a real error status isn't hidden behind a 401
 *   GET /api/{v}/stock        scope inventory.read
 *   PUT /api/{v}/stock        scope inventory.write AND role ADMIN   (least privilege: order-service only reads)
 *   anything else             denied
 * </pre>
 * Stateless (no session), CSRF off (no cookies: a token on every request). 401 / 403 as Problem Details
 * ({@link ProblemDetailsSecurityHandlers}); one access-log line per request ({@link AccessLogFilter}), which runs
 * first so it also records requests refused by the certificate check.
 * <p>
 * Defence in depth: order-service decides whether a user may create an order; inventory-service still checks every
 * call itself, on a mutually authenticated, encrypted connection.
 */
@Configuration
@EnableConfigurationProperties({ InventorySecurityProperties.class, MtlsProperties.class })
public class SecurityConfig {

	private static final Logger log = LoggerFactory.getLogger(SecurityConfig.class);

	@Bean
	SecurityFilterChain apiSecurity(HttpSecurity http, JwtDecoder jwtDecoder, MtlsProperties mtls) throws Exception {
		log.info("Callers need a client certificate from the platform CA; allowed workloads={}",
				mtls.allowedWorkloads());
		// Both must hold (a typed variable, so allOf(...) infers the request-rule type)
		AuthorizationManager<RequestAuthorizationContext> changeStock = AuthorizationManagers.allOf(
				AuthorityAuthorizationManager.hasAuthority("SCOPE_inventory.write"),
				AuthorityAuthorizationManager.hasRole("ADMIN"));
		http
				.csrf(csrf -> csrf.disable())
				.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
				.authorizeHttpRequests(auth -> auth
						.requestMatchers("/actuator/health", "/actuator/health/**").permitAll()
						.requestMatchers("/error").permitAll()
						.requestMatchers(HttpMethod.GET, "/api/*/stock").hasAuthority("SCOPE_inventory.read")
						.requestMatchers(HttpMethod.PUT, "/api/*/stock").access(changeStock)
						.anyRequest().denyAll())
				.oauth2ResourceServer(resourceServer -> resourceServer
						.jwt(jwt -> jwt.decoder(jwtDecoder).jwtAuthenticationConverter(tokenAuthenticationConverter()))
						.authenticationEntryPoint(ProblemDetailsSecurityHandlers.unauthorized()))
				// Order: access log -> client certificate -> bearer token
				.addFilterBefore(new ClientCertificateFilter(mtls), BearerTokenAuthenticationFilter.class)
				.addFilterBefore(new AccessLogFilter(), ClientCertificateFilter.class)
				.exceptionHandling(e -> e
						.authenticationEntryPoint(ProblemDetailsSecurityHandlers.unauthorized())
						.accessDeniedHandler(ProblemDetailsSecurityHandlers.forbidden()));
		return http.build();
	}

	/**
	 * Verifies tokens from the auth-server. {@link SupplierJwtDecoder} creates the real decoder on the first token, so
	 * the auth-server needn't be running when this service starts.
	 */
	@Bean
	JwtDecoder jwtDecoder(InventorySecurityProperties properties) {
		return new SupplierJwtDecoder(() -> {
			NimbusJwtDecoder decoder = JwtDecoders.fromIssuerLocation(properties.issuerUri());
			decoder.setJwtValidator(tokenValidator(properties.issuerUri(), properties.audience()));
			return decoder;
		});
	}

	/** Issuer, expiry / not-before (Spring's defaults, 60 s clock skew) and our audience. Static so tests can use it. */
	static OAuth2TokenValidator<Jwt> tokenValidator(String issuerUri, String audience) {
		OAuth2TokenValidator<Jwt> audienceCheck = new JwtClaimValidator<List<String>>("aud",
				aud -> aud != null && aud.contains(audience));
		return new DelegatingOAuth2TokenValidator<>(JwtValidators.createDefaultWithIssuer(issuerUri), audienceCheck);
	}

	/** Principal name = the token's {@code sub} (a client id such as {@code order-service}); rights from its claims. */
	static JwtAuthenticationConverter tokenAuthenticationConverter() {
		JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
		converter.setJwtGrantedAuthoritiesConverter(new InventoryTokenAuthorities());
		return converter;
	}
}
