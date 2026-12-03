package io.github.debajdutta.authserver.security;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.server.authorization.OAuth2TokenType;
import org.springframework.security.oauth2.server.authorization.token.JwtEncodingContext;
import org.springframework.security.oauth2.server.authorization.token.OAuth2TokenCustomizer;

import java.util.List;

/**
 * Extra claims in the tokens this server issues.
 * <p>
 * The API (order-service) authorizes on roles, so a user's roles must travel inside the access
 * token: {@code "roles": ["READER"]}. Spring Authorization Server calls every
 * {@link OAuth2TokenCustomizer} bean for {@link JwtEncodingContext} just before it signs a JWT;
 * Spring Boot picks the bean up, no other wiring.
 * <p>
 * Decisions:
 * <ul>
 *   <li>Claim name {@code roles}, as in Microsoft Entra ID, so later only the values differ.</li>
 *   <li>Only the roles the user is <em>assigned</em> ({@code READER}); what a role implies
 *       (ADMIN includes WRITER) is the API's rule and stays in order-service.</li>
 *   <li>Access token only: the ID token is for the client, which doesn't need roles.</li>
 *   <li>User tokens: the signed-in user's roles. Client Credentials tokens (no user): the
 *       <b>application roles</b> assigned to the client ({@link ClientRolesProperties}), e.g.
 *       {@code order-batch} → {@code READER}. Same claim, so the API needs no separate rules for machines.</li>
 *   <li>No roles → no claim (noah), as Entra does; the API treats that as "no roles".</li>
 *   <li>Only {@code ROLE_*} authorities: Spring Security 7 also records how the user signed in
 *       ({@code FACTOR_PASSWORD}), which doesn't belong in an API token.</li>
 * </ul>
 * Roles are a snapshot taken when the token is issued: a role change applies with the next
 * token (at most 5 minutes here), not on the next request as with database lookups.
 */
@Configuration
@EnableConfigurationProperties(ClientRolesProperties.class)
public class TokenClaimsConfig {

	private static final String ROLE_PREFIX = "ROLE_";

	@Bean
	OAuth2TokenCustomizer<JwtEncodingContext> rolesInAccessToken(ClientRolesProperties clientRoles) {
		return context -> {
			if (!OAuth2TokenType.ACCESS_TOKEN.equals(context.getTokenType())) {
				return;
			}
			List<String> roles = AuthorizationGrantType.CLIENT_CREDENTIALS.equals(context.getAuthorizationGrantType())
					// No user: the client acts for itself, with the roles assigned to the application
					? clientRoles.rolesOf(context.getRegisteredClient().getClientId()).stream().sorted().toList()
					// A user signed in: the roles assigned to that person
					: context.getPrincipal().getAuthorities().stream()
							.map(GrantedAuthority::getAuthority)
							.filter(authority -> authority.startsWith(ROLE_PREFIX))
							.map(authority -> authority.substring(ROLE_PREFIX.length()))
							.sorted()
							.toList();
			if (!roles.isEmpty()) {
				context.getClaims().claim("roles", roles);
			}
		};
	}
}
