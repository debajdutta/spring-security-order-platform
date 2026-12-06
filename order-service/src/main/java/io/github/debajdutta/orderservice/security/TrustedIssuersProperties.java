package io.github.debajdutta.orderservice.security;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Which token issuers this API trusts, and how to read each one's access tokens ({@code app.security.issuers.*}).
 * Every configured issuer is trusted; each comes from its own Spring profile, so the active profiles decide:
 * <pre>
 *   (no profile)              auth-server   (spring.profiles.default=auth-server)
 *   auth-server               auth-server   application-auth-server.properties
 *   entra                     Entra         application-entra.properties
 *   auth-server,entra         both
 * </pre>
 * Adding an issuer is one more profile file. Example settings:
 * <pre>
 *   app.security.issuers.auth-server.issuer-uri=http://localhost:9000
 *   app.security.issuers.auth-server.audience=order-service
 *   app.security.issuers.entra.issuer-uri=https://login.microsoftonline.com/&lt;tenant&gt;/v2.0
 *   app.security.issuers.entra.principal-claim=oid
 *   app.security.issuers.entra.id-prefix=entra:
 *   app.security.issuers.entra.roles[Orders.Reader]=READER
 * </pre>
 * <b>Why per issuer.</b> Each issuer has its own keys, its own audience for this API, and its own claim names
 * (our auth-server: {@code sub}, {@code roles: [READER]}, {@code scope}; Microsoft Entra ID: {@code oid},
 * {@code roles: [Orders.Reader]}, {@code scp}). Each token is verified and read with the settings of the issuer that
 * signed it; the access rules in {@link SecurityConfig} are the same for all.
 * <p>
 * <b>The configured issuers are the allow-list.</b> The issuer is chosen from the token's {@code iss} before the
 * token is verified. Only issuers configured here are ever contacted for keys; any other {@code iss} is rejected
 * (401 "Invalid issuer") without a network call, so a token can't make the service fetch keys from an address of the
 * sender's choice (SSRF).
 *
 * @param issuers settings per issuer name (the name appears in logs as {@code issuer=<name>})
 */
@ConfigurationProperties("app.security")
public record TrustedIssuersProperties(Map<String, Issuer> issuers) {

    public TrustedIssuersProperties {
        issuers = issuers == null ? Map.of() : Map.copyOf(issuers);
    }

    /**
     * The trusted issuers with their names (sorted by name), checked: at least one, each with an issuer URI, no two
     * with the same issuer URI. Called at startup, so a misconfiguration stops the app with a clear message instead
     * of rejecting every token later.
     */
    public List<Named> trusted() {
        if (issuers.isEmpty()) {
            throw new IllegalStateException("No token issuer configured (app.security.issuers.*): activate at least one"
                    + " issuer profile, e.g. SPRING_PROFILES_ACTIVE=auth-server (with debug: auth-server,debug)");
        }
        List<Named> result = new ArrayList<>();
        Set<String> uris = new HashSet<>();
        new TreeMap<>(issuers).forEach((name, issuer) -> {
            if (issuer.issuerUri() == null || issuer.issuerUri().isBlank()) {
                throw new IllegalStateException("Token issuer '" + name + "' has no issuer-uri (app.security.issuers."
                        + name + ".issuer-uri)");
            }
            if (!uris.add(issuer.issuerUri())) {
                throw new IllegalStateException("Two token issuers have the same issuer-uri: " + issuer.issuerUri());
            }
            result.add(new Named(name, issuer));
        });
        return result;
    }

    /** An issuer's settings with its name (the name appears in logs as {@code issuer=<name>}). */
    public record Named(String name, Issuer settings) {
    }

    /**
     * One issuer: which tokens it signs, and how its names translate into ours.
     * <p>
     * Translation rules for {@code roles} and {@code scopes}: <b>empty</b> (the default) = names are used as they are
     * (our auth-server already uses our names); <b>configured</b> = an allow-list, only mapped names count and any
     * other role or scope in the token is ignored (so a role someone adds at the issuer, even one called
     * {@code ADMIN}, can't silently become our {@code ROLE_ADMIN}). This is also how one could limit what an issuer
     * may grant: leave a role out of its mapping.
     *
     * @param issuerUri      the issuer's {@code iss}; its keys are found via {@code <issuer-uri>/.well-known/...}
     * @param audience       the {@code aud} its tokens must carry for this API (our auth-server: {@code order-service};
     *                       Entra v2: the API's application ID)
     * @param principalClaim the claim that identifies the caller: {@code sub}, or {@code oid} for Entra (Entra's
     *                       {@code sub} differs per application; {@code preferred_username} can be renamed)
     * @param idPrefix       put before the caller's ID, e.g. {@code entra:}. An ID is only unique within its issuer
     *                       (OpenID Connect Core 5.7: issuer + subject is the stable identifier); with several issuers
     *                       the prefix keeps two different people from ever sharing an ID, and so each other's orders.
     *                       Empty for our auth-server, so its existing IDs (and orders) stay as they are.
     * @param roles          token role name to our role name, e.g. {@code Orders.Writer -> WRITER}
     * @param scopes         token scope name to our scope name, e.g. {@code Orders.Write -> orders.write}
     * @param appToken       how this issuer's application tokens are recognised and what their roles grant; off by default
     */
    public record Issuer(String issuerUri, String audience, @DefaultValue("sub") String principalClaim,
                         @DefaultValue("") String idPrefix, Map<String, String> roles, Map<String, String> scopes,
                         AppToken appToken) {

        public Issuer {
            principalClaim = principalClaim == null || principalClaim.isBlank() ? "sub" : principalClaim;
            idPrefix = idPrefix == null ? "" : idPrefix;
            roles = roles == null ? Map.of() : Map.copyOf(roles);
            scopes = scopes == null ? Map.of() : Map.copyOf(scopes);
            appToken = appToken == null ? AppToken.OFF : appToken;
        }

        /** Our auth-server's way: subject {@code sub}, no prefix, names as they are, no app-token handling. */
        public static Issuer passThrough() {
            return new Issuer(null, null, "sub", "", Map.of(), Map.of(), AppToken.OFF);
        }

        @Override
        public String toString() {
            return "iss=" + issuerUri + ", audience=" + audience + ", principal claim=" + principalClaim
                    + ", id prefix=" + (idPrefix.isEmpty() ? "none" : idPrefix)
                    + ", role mapping=" + (roles.isEmpty() ? "none (names as in the token)" : roles)
                    + ", scope mapping=" + (scopes.isEmpty() ? "none (names as in the token)" : scopes)
                    + ", app tokens: " + appToken;
        }
    }

    /**
     * Application tokens ({@code app.security.issuers.<name>.app-token.*}): a client acting for itself (Client
     * Credentials).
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
