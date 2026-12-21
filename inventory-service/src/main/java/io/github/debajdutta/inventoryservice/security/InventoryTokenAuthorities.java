package io.github.debajdutta.inventoryservice.security;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import org.springframework.core.convert.converter.Converter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;

/**
 * A verified token's rights as Spring authorities:
 * <pre>
 *   "scope": ["inventory.read"]   -&gt;  SCOPE_inventory.read   (what the client app was granted)
 *   "roles": ["ADMIN"]            -&gt;  ROLE_ADMIN             (an application role, or a user's role)
 * </pre>
 * Spring's default converter reads only the scopes; our auth-server puts roles in a "roles" claim (as Entra does).
 */
public final class InventoryTokenAuthorities implements Converter<Jwt, Collection<GrantedAuthority>> {

	private final JwtGrantedAuthoritiesConverter scopes = new JwtGrantedAuthoritiesConverter();

	@Override
	public Collection<GrantedAuthority> convert(Jwt jwt) {
		List<GrantedAuthority> authorities = new ArrayList<>(scopes.convert(jwt));
		List<String> roles = jwt.getClaimAsStringList("roles");
		if (roles != null) {
			roles.forEach(role -> authorities.add(new SimpleGrantedAuthority("ROLE_" + role)));
		}
		return authorities;
	}
}
