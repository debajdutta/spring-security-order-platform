package io.github.debajdutta.orderservice.security;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.util.Map;

/**
 * How to read the identity provider's access tokens: which claim names the user, and how the provider's role and
 * scope names translate into the names our access rules use ({@code app.security.token.*}).
 * <p>
 * Why a translation: each provider has its own naming. Our auth-server issues {@code roles: ["READER"]} and
 * {@code scope: ["orders.read"]}; Microsoft Entra ID issues {@code roles: ["Orders.Reader"]} and
 * {@code scp: "Orders.Read"} (Entra's convention). Instead of renaming things in the provider, or writing the
 * rules in {@link SecurityConfig} once per provider, the names are mapped here, at the edge. The rules,
 * the role hierarchy and the ownership checks then stay the same whoever issued the token
 * (an "anti-corruption layer": the outside model doesn't leak into ours).
 * <pre>
 *   # application-entra.properties
 *   app.security.token.principal-claim=oid
 *   app.security.token.roles[Orders.Reader]=READER
 *   app.security.token.scopes[Orders.Read]=orders.read
 * </pre>
 * Rules for each mapping:
 * <ul>
 *   <li><b>Empty</b> (the default): names are used as they are. Our auth-server already uses our names.</li>
 *   <li><b>Configured</b>: an <b>allow-list</b>. Only mapped names become authorities; any other role or scope in
 *       the token is ignored (logged at DEBUG). So a role someone adds in the provider, say {@code ADMIN},
 *       can't silently turn into our {@code ROLE_ADMIN}. Deny by default.</li>
 * </ul>
 *
 * @param principalClaim the claim that identifies the caller: who is logged, who becomes {@code createdBy},
 *                       whose orders are "own". {@code sub} for our auth-server. {@code oid} for Entra: Entra's
 *                       {@code sub} differs per application (pairwise), {@code oid} is the user's stable object ID
 *                       in the tenant, and {@code preferred_username} can be renamed, so it is never used to authorize.
 * @param roles          token role name to our role name ({@link Roles}), e.g. {@code Orders.Writer -> WRITER}
 * @param scopes         token scope name to our scope name, e.g. {@code Orders.Write -> orders.write}
 * @param appToken       how application tokens (Client Credentials, no user) are recognised and what their roles
 *                       grant; off by default
 */
@ConfigurationProperties("app.security.token")
public record TokenClaimsProperties(
        @DefaultValue("sub") String principalClaim,
        Map<String, String> roles,
        Map<String, String> scopes,
        AppToken appToken) {

    public TokenClaimsProperties {
        roles = roles == null ? Map.of() : Map.copyOf(roles);
        scopes = scopes == null ? Map.of() : Map.copyOf(scopes);
        appToken = appToken == null ? AppToken.OFF : appToken;
    }

    /** Our auth-server's tokens: subject {@code sub}, names used as they are, no special handling of app tokens. */
    public static TokenClaimsProperties defaults() {
        return new TokenClaimsProperties("sub", Map.of(), Map.of(), AppToken.OFF);
    }

    /**
     * Application tokens ({@code app.security.token.app-token.*}): a client acting for itself (Client Credentials).
     * <p>
     * Why this exists: our rules need a scope AND a role. Our auth-server puts both into an application token
     * ({@code scope: orders.read}, {@code roles: [READER]}). Microsoft Entra ID doesn't: an application permission
     * arrives in {@code roles} only, with no {@code scp}, because there is no user who delegated anything. The
     * application permission is the app's only grant, so it plays both parts: for an application token, a role
     * listed in {@code roleScopes} also grants that scope. User tokens are never affected (their {@code scp} decides).
     * <p>
     * The token must say it is an application token: {@code claim} = {@code value} (Entra: {@code idtyp} =
     * {@code app}, an optional claim requested in infra/entra/api.tf). "No {@code scp}" is not used as a sign: a
     * token can lack it for other reasons, and guessing would fail open. Without the marker: no extra scope (403).
     *
     * @param claim      claim that marks an application token, e.g. {@code idtyp}; empty = feature off
     * @param value      its value in application tokens, e.g. {@code app}
     * @param roleScopes token role name (as in the token) to the scope it grants, e.g. {@code Orders.Reader -> orders.read}
     */
    public record AppToken(String claim, String value, Map<String, String> roleScopes) {

        static final AppToken OFF = new AppToken(null, null, Map.of());

        public AppToken {
            roleScopes = roleScopes == null ? Map.of() : Map.copyOf(roleScopes);
        }

        /** True when application tokens are recognised (claim and value configured). */
        public boolean enabled() {
            return claim != null && !claim.isBlank() && value != null && !value.isBlank();
        }

        @Override
        public String toString() {
            return enabled() ? claim + "=" + value + ", role scopes=" + roleScopes : "off";
        }
    }
}
