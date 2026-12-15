package io.github.debajdutta.authserver.security;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.server.authorization.OAuth2TokenType;
import org.springframework.security.oauth2.server.authorization.token.JwtEncodingContext;
import org.springframework.security.oauth2.server.authorization.token.OAuth2TokenCustomizer;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

/**
 * Extra claims in the access tokens this server issues. Spring Authorization Server calls the
 * {@link OAuth2TokenCustomizer} bean for {@link JwtEncodingContext} just before it signs a JWT; Spring Boot
 * picks the bean up, no other wiring. (It uses a single customizer, so all claims are added here.)
 * Only access tokens are changed: the ID token is for the client and keeps its defaults.
 *
 * <h2>{@code roles}: who may do what</h2>
 * The API (order-service) authorizes on roles, so they travel in the access token: {@code "roles": ["READER"]}.
 * <ul>
 *   <li>Claim name {@code roles}, as in Microsoft Entra ID, so later only the values differ.</li>
 *   <li>Only the roles the user is <em>assigned</em> ({@code READER}); what a role implies
 *       (ADMIN includes WRITER) is the API's rule and stays in order-service.</li>
 *   <li>User tokens: the signed-in user's roles. Client Credentials tokens (no user): the
 *       <b>application roles</b> assigned to the client ({@link ClientRolesProperties}), e.g.
 *       {@code order-batch} → {@code READER}. Same claim, so the API needs no separate rules for machines.</li>
 *   <li>No roles → no claim (noah), as Entra does; the API treats that as "no roles".</li>
 *   <li>Only {@code ROLE_*} authorities: Spring Security 7 also records how the user signed in
 *       ({@code FACTOR_PASSWORD}), which doesn't belong in an API token.</li>
 * </ul>
 * Roles are a snapshot taken when the token is issued: a role change applies with the next token.
 * <p>
 * List claims are handed over as {@link ArrayList}: the claims are also saved with the authorization in the
 * database (as JSON, see {@link ClientsConfig}) and read back later, and Spring Security only recreates allow-listed
 * classes. {@code List.of()} / {@code Stream.toList()} create JDK-internal list classes that are not on that list.
 *
 * Every issued access token is logged once ({@link SecurityEventLog}): who, which client, grant, audience,
 * scopes and roles; never the token itself.
 *
 * <h2>{@code aud} and {@code client_id}: which API the token is for, and which app asked</h2>
 * By default Spring Authorization Server puts the <em>client</em> in {@code aud}. But {@code aud} should name
 * the <em>API the token is meant for</em>, so each API can reject tokens issued for another one
 * (RFC 7519 §4.1.3: a recipient that doesn't find itself in {@code aud} must reject the token; RFC 9068 §4:
 * resource servers must validate {@code aud}; RFC 9700: access tokens should be audience-restricted).
 * Without it, every API trusting this issuer accepts every token: a token leaked from, or issued for, one
 * service could be replayed against all others.
 * <ul>
 *   <li>{@code aud} = the API(s) owning the granted scopes ({@link ScopeAudiencesProperties}):
 *       {@code orders.read} → {@code order-service}. As in Entra, where scopes are defined on an API.</li>
 *   <li>{@code client_id} = the app that obtained the token (RFC 9068 §2.2; Entra calls it {@code azp}),
 *       so it stays visible for logs and client allow-lists after leaving {@code aud}.</li>
 *   <li>A token with no API scope (only {@code openid}, {@code profile}) keeps the default {@code aud};
 *       it is only good for this server's own {@code /userinfo}.</li>
 * </ul>
 */
@Configuration
@EnableConfigurationProperties({ClientRolesProperties.class, ScopeAudiencesProperties.class})
public class TokenClaimsConfig {

	private static final String ROLE_PREFIX = "ROLE_";

	@Bean
	OAuth2TokenCustomizer<JwtEncodingContext> accessTokenClaims(ClientRolesProperties clientRoles,
			ScopeAudiencesProperties scopeAudiences) {
		return context -> {
			if (!OAuth2TokenType.ACCESS_TOKEN.equals(context.getTokenType())) {
				return;
			}
			String clientId = context.getRegisteredClient().getClientId();

			// roles
			List<String> roles = AuthorizationGrantType.CLIENT_CREDENTIALS.equals(context.getAuthorizationGrantType())
					// No user: the client acts for itself, with the roles assigned to the application
					? clientRoles.rolesOf(clientId).stream().sorted().toList()
					// A user signed in: the roles assigned to that person
					: context.getPrincipal().getAuthorities().stream()
							.map(GrantedAuthority::getAuthority)
							.filter(authority -> authority.startsWith(ROLE_PREFIX))
							.map(authority -> authority.substring(ROLE_PREFIX.length()))
							.sorted()
							.toList();
			if (!roles.isEmpty()) {
				context.getClaims().claim("roles", new ArrayList<>(roles));
			}

			// aud = the API(s) the token is for; client_id = the app that asked
			List<String> audiences = scopeAudiences.audiencesFor(context.getAuthorizedScopes());
			if (!audiences.isEmpty()) {
				context.getClaims().audience(new ArrayList<>(audiences));
			}
			context.getClaims().claim("client_id", clientId);

			SecurityEventLog.accessTokenIssued(context.getPrincipal().getName(), clientId,
					context.getAuthorizationGrantType().getValue(),
					audiences.isEmpty() ? List.of(clientId) : audiences,
					new TreeSet<>(context.getAuthorizedScopes()), roles);
		};
	}
}
