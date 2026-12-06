package io.github.debajdutta.orderservice.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * Turns an access token into the authorities our access rules check.
 * <p>
 * Spring's default ({@link JwtGrantedAuthoritiesConverter}) reads only the scopes: the {@code scope} claim (our
 * auth-server, a list) or {@code scp} (Microsoft Entra ID, one space-separated string), giving
 * {@code SCOPE_orders.read}. Our rules are role-based too, so the token's {@code roles} claim is added:
 * <pre>
 *   our auth-server:  "scope": ["orders.read", "orders.write"], "roles": ["READER"]
 *   Entra:            "scp": "Orders.Read Orders.Write",        "roles": ["Orders.Reader"]
 *   authorities:      SCOPE_orders.read, SCOPE_orders.write, ROLE_READER     (the same for both)
 * </pre>
 * Each issuer's names are translated with its mappings ({@link TrustedIssuersProperties.Issuer}): an empty mapping keeps names
 * as they are; a configured mapping is an allow-list (unmapped names are dropped and logged at DEBUG).
 * <p>
 * <b>Application tokens</b> (a client acting for itself, no user): Entra puts the application permission in
 * {@code roles} and sends no {@code scp}. When the token is marked as an application token
 * ({@link TrustedIssuersProperties.AppToken}, Entra: {@code idtyp=app}), each of its roles listed there also grants
 * a scope, so the batch job's token gives the same authorities as with our auth-server:
 * <pre>
 *   Entra:        "idtyp": "app", "roles": ["Orders.Reader"]           (no scp)
 *   authorities:  SCOPE_orders.read, ROLE_READER
 * </pre>
 * SecurityConfig's rules require both: a scope (what the client app may do) and a role (what the user may do).
 * The role hierarchy (ADMIN includes WRITER) is applied by SecurityConfig, not here: the token carries only the
 * role the user is assigned. A token without {@code roles} (a user with no role) gets scopes only; a token without
 * scopes (an application token from Entra, Client Credentials) gets roles only.
 * <p>
 * Where roles appear differs per identity provider ({@code roles} in our auth-server and in Entra,
 * {@code realm_access.roles} in Keycloak, ...), so this is the class to adapt when the API trusts another provider.
 */
public class TokenAuthorities implements Converter<Jwt, Collection<GrantedAuthority>> {

    static final String ROLES_CLAIM = "roles";
    private static final String SCOPE_PREFIX = "SCOPE_";
    private static final String ROLE_PREFIX = "ROLE_";

    private static final Logger log = LoggerFactory.getLogger(TokenAuthorities.class);

    private final JwtGrantedAuthoritiesConverter scopes = new JwtGrantedAuthoritiesConverter();
    private final Map<String, String> roleMapping;
    private final Map<String, String> scopeMapping;
    private final TrustedIssuersProperties.AppToken appToken;

    /** Names used as they are (our auth-server's tokens). */
    public TokenAuthorities() {
        this(TrustedIssuersProperties.Issuer.passThrough());
    }

    /** Reads tokens with this issuer's mappings and app-token settings. */
    public TokenAuthorities(TrustedIssuersProperties.Issuer issuer) {
        this.roleMapping = issuer.roles();
        this.scopeMapping = issuer.scopes();
        this.appToken = issuer.appToken();
    }

    @Override
    public Collection<GrantedAuthority> convert(Jwt jwt) {
        List<GrantedAuthority> authorities = new ArrayList<>();
        for (GrantedAuthority scope : scopes.convert(jwt)) {
            String name = translate(scope.getAuthority().substring(SCOPE_PREFIX.length()), scopeMapping, "scope");
            if (name != null) {
                authorities.add(new SimpleGrantedAuthority(SCOPE_PREFIX + name));
            }
        }
        List<String> roles = jwt.getClaimAsStringList(ROLES_CLAIM);
        if (roles != null) {
            boolean applicationToken = isApplicationToken(jwt);
            for (String role : roles) {
                String name = translate(role, roleMapping, "role");
                if (name != null) {
                    authorities.add(new SimpleGrantedAuthority(ROLE_PREFIX + name));
                }
                if (applicationToken) {
                    String scope = appToken.roleScopes().get(role);
                    if (scope != null && authorities.stream().noneMatch(a -> a.getAuthority().equals(SCOPE_PREFIX + scope))) {
                        log.debug("Application token: role '{}' grants scope '{}'", LogSafe.value(role), scope);
                        authorities.add(new SimpleGrantedAuthority(SCOPE_PREFIX + scope));
                    }
                }
            }
        }
        return authorities;
    }

    /** The token says it is an application token (e.g. Entra's {@code idtyp=app}); off unless configured. */
    private boolean isApplicationToken(Jwt jwt) {
        return appToken.enabled() && appToken.value().equals(jwt.getClaimAsString(appToken.claim()));
    }

    /** Our name for a token's role or scope; {@code null} = not in the allow-list, ignore it. */
    private static String translate(String name, Map<String, String> mapping, String kind) {
        if (mapping.isEmpty()) {
            return name;
        }
        String ours = mapping.get(name);
        if (ours == null) {
            // DEBUG, not WARN: a token may legitimately carry roles or scopes meant for other APIs (e.g. openid)
            log.debug("Ignored token {} '{}' (not mapped)", kind, LogSafe.value(name));
        }
        return ours;
    }
}
