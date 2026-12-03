package io.github.debajdutta.authserver.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * Which API (audience) owns which scopes: {@code app.security.scope-audiences.<scope prefix>=<api id>}, e.g.
 * {@code app.security.scope-audiences.orders=order-service} means scopes {@code orders.read} and
 * {@code orders.write} belong to the API {@code order-service}.
 * <p>
 * An access token carrying such scopes gets that API as its audience ({@code aud}), and each API accepts only
 * tokens with its own name in {@code aud} (RFC 7519 §4.1.3, RFC 9068 §4). This is the same idea as Microsoft
 * Entra ID, where a scope is always defined on an API ({@code api://order-service/Orders.Read}) and the token's
 * {@code aud} is that API. A new API is one more line here.
 *
 * @param scopeAudiences scope prefix (the part before the first dot) → API identifier
 */
@ConfigurationProperties("app.security")
public record ScopeAudiencesProperties(Map<String, String> scopeAudiences) {

	public ScopeAudiencesProperties {
		scopeAudiences = scopeAudiences == null ? Map.of() : Map.copyOf(scopeAudiences);
	}

	/** The APIs owning these scopes, sorted; empty when none is known (e.g. only {@code openid}, {@code profile}). */
	public List<String> audiencesFor(Collection<String> scopes) {
		TreeSet<String> audiences = new TreeSet<>();
		for (String scope : scopes) {
			int dot = scope.indexOf('.');
			if (dot > 0) {
				String api = scopeAudiences.get(scope.substring(0, dot));
				if (api != null) {
					audiences.add(api);
				}
			}
		}
		return List.copyOf(audiences);
	}
}
