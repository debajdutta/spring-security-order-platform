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
 */
@ConfigurationProperties("app.security.token")
public record TokenClaimsProperties(
        @DefaultValue("sub") String principalClaim,
        Map<String, String> roles,
        Map<String, String> scopes) {

    public TokenClaimsProperties {
        roles = roles == null ? Map.of() : Map.copyOf(roles);
        scopes = scopes == null ? Map.of() : Map.copyOf(scopes);
    }

    /** Our auth-server's tokens: subject {@code sub}, names used as they are. */
    public static TokenClaimsProperties defaults() {
        return new TokenClaimsProperties("sub", Map.of(), Map.of());
    }
}
