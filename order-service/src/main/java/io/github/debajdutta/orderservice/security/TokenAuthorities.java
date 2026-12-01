package io.github.debajdutta.orderservice.security;

import org.springframework.core.convert.converter.Converter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Turns an access token into the authorities our access rules check.
 * <p>
 * Spring's default ({@link JwtGrantedAuthoritiesConverter}) reads only the {@code scope} claim
 * ({@code SCOPE_orders.read}). Our rules are role-based, so we add the token's {@code roles} claim:
 * <pre>
 *   token:        "scope": ["orders.read", "orders.write"], "roles": ["READER"]
 *   authorities:  SCOPE_orders.read, SCOPE_orders.write, ROLE_READER
 * </pre>
 * Roles decide access today ({@code hasRole(...)} in SecurityConfig); scopes are kept so rules can
 * require both later. The role hierarchy (ADMIN includes WRITER) is applied by SecurityConfig, not
 * here: the token carries only the role the user is assigned. A token without {@code roles}
 * (a user with no role, or a client acting for itself) gets scopes only.
 * <p>
 * Where roles appear differs per identity provider ({@code roles} in our auth-server and in
 * Microsoft Entra ID, {@code realm_access.roles} in Keycloak, ...), so this is the class to adapt
 * when the API trusts another provider.
 */
public class TokenAuthorities implements Converter<Jwt, Collection<GrantedAuthority>> {

    static final String ROLES_CLAIM = "roles";

    private final JwtGrantedAuthoritiesConverter scopes = new JwtGrantedAuthoritiesConverter();

    @Override
    public Collection<GrantedAuthority> convert(Jwt jwt) {
        List<GrantedAuthority> authorities = new ArrayList<>(scopes.convert(jwt));
        List<String> roles = jwt.getClaimAsStringList(ROLES_CLAIM);
        if (roles != null) {
            roles.forEach(role -> authorities.add(new SimpleGrantedAuthority("ROLE_" + role)));
        }
        return authorities;
    }
}
