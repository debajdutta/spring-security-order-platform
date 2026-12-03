package io.github.debajdutta.authserver.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;
import java.util.Map;

/**
 * <b>Application roles</b>: roles assigned to a client application itself, for tokens it gets with the
 * Client Credentials flow (no user involved). Configured as
 * {@code app.security.client-roles.<client-id>=<ROLE>[,<ROLE>...]}, e.g.
 * {@code app.security.client-roles.order-batch=READER}.
 * <p>
 * Why: a user's token carries the roles an administrator assigned to that <em>person</em>. A backend job has
 * no person behind it, so without this its token would carry scopes only, and an API that requires a role
 * would reject it. Assigning a role to the <em>client</em> is the same, reviewable decision ("this job may
 * read orders") made for a machine, so the API can apply one authorization model to users and services.
 * Microsoft Entra ID works the same way: "application permissions" are app roles assigned to an application,
 * and they appear in the {@code roles} claim of its client-credentials tokens.
 *
 * @param clientRoles client id → roles assigned to that client
 */
@ConfigurationProperties("app.security")
public record ClientRolesProperties(Map<String, List<String>> clientRoles) {

	public ClientRolesProperties {
		clientRoles = clientRoles == null ? Map.of() : Map.copyOf(clientRoles);
	}

	/** Roles assigned to this client; empty when it has none (its tokens then carry scopes only). */
	public List<String> rolesOf(String clientId) {
		return clientRoles.getOrDefault(clientId, List.of());
	}
}
