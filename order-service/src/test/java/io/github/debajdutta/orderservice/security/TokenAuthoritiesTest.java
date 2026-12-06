package io.github.debajdutta.orderservice.security;

import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Token claims → Spring authorities, without Spring context: our auth-server's names and Entra's mapped names. */
class TokenAuthoritiesTest {

    private final TokenAuthorities converter = new TokenAuthorities();

    @Test
    void rolesAndScopesBecomeAuthorities() {
        Jwt token = token().claim("scope", "orders.read orders.write").claim("roles", List.of("READER")).build();

        assertThat(names(converter.convert(token)))
                .containsExactlyInAnyOrder("SCOPE_orders.read", "SCOPE_orders.write", "ROLE_READER");
    }

    @Test
    void tokenWithoutRolesGetsScopesOnly() {
        // noah (no role), or a client acting for itself (client credentials)
        Jwt token = token().claim("scope", "orders.read").build();

        assertThat(names(converter.convert(token))).containsExactly("SCOPE_orders.read");
    }

    @Test
    void scopeClaimAsListIsReadToo() {
        // our auth-server writes scope as a JSON array, Entra as a space-separated string ("scp")
        Jwt token = token().claim("scope", List.of("openid", "orders.read")).claim("roles", List.of("ADMIN")).build();

        assertThat(names(converter.convert(token)))
                .containsExactlyInAnyOrder("SCOPE_openid", "SCOPE_orders.read", "ROLE_ADMIN");
    }

    // ---------- Microsoft Entra ID: names translated with the mapping of profile "entra" ----------

    /** The same mapping as application-entra.properties. */
    private static final TrustedIssuersProperties.Issuer ENTRA = new TrustedIssuersProperties.Issuer(
            "https://login.microsoftonline.com/tenant/v2.0", "api-client-id", "oid", "entra:",
            Map.of("Orders.Reader", "READER", "Orders.Writer", "WRITER", "Orders.Admin", "ADMIN"),
            Map.of("Orders.Read", "orders.read", "Orders.Write", "orders.write"),
            new TrustedIssuersProperties.AppToken("idtyp", "app", Map.of("Orders.Reader", "orders.read")));

    private final TokenAuthorities entra = new TokenAuthorities(ENTRA);

    @Test
    void entraScpStringAndAppRolesAreMappedToOurNames() {
        Jwt token = token().claim("scp", "Orders.Read Orders.Write").claim("roles", List.of("Orders.Writer")).build();

        assertThat(names(entra.convert(token)))
                .containsExactlyInAnyOrder("SCOPE_orders.read", "SCOPE_orders.write", "ROLE_WRITER");
    }

    @Test
    void unmappedRolesAndScopesAreIgnored() {
        // Allow-list: a role named like ours ("ADMIN") or meant for another API doesn't become one of our authorities
        Jwt token = token().claim("scp", "Orders.Read User.Read").claim("roles", List.of("ADMIN", "Orders.Reader")).build();

        assertThat(names(entra.convert(token))).containsExactlyInAnyOrder("SCOPE_orders.read", "ROLE_READER");
    }

    // ---------- Application tokens (Client Credentials): the application permission also grants the scope ----------

    @Test
    void applicationTokenRoleAlsoGrantsItsScope() {
        // Entra: no scp (nothing delegated), idtyp=app marks the token as an application token
        Jwt token = token().claim("idtyp", "app").claim("roles", List.of("Orders.Reader")).build();

        assertThat(names(entra.convert(token))).containsExactlyInAnyOrder("ROLE_READER", "SCOPE_orders.read");
    }

    @Test
    void withoutTheApplicationMarkerNoScopeIsGranted() {
        // No idtyp=app: not recognised as an application token -> role only -> 403 (fails closed, no guessing from "no scp")
        Jwt token = token().claim("roles", List.of("Orders.Reader")).build();

        assertThat(names(entra.convert(token))).containsExactly("ROLE_READER");
    }

    @Test
    void userTokenRoleNeverGrantsAScope() {
        // A user's token: scp decides. Here scp has only Orders.Read, so the Writer role doesn't add orders.write
        Jwt token = token().claim("idtyp", "user").claim("scp", "Orders.Read").claim("roles", List.of("Orders.Writer")).build();

        assertThat(names(entra.convert(token))).containsExactlyInAnyOrder("SCOPE_orders.read", "ROLE_WRITER");
    }

    @Test
    void applicationRoleWithoutScopeGrantGrantsNoScope() {
        // Only roles listed in app-token.role-scopes grant a scope
        Jwt token = token().claim("idtyp", "app").claim("roles", List.of("Orders.Writer")).build();

        assertThat(names(entra.convert(token))).containsExactly("ROLE_WRITER");
    }

    @Test
    void applicationTokenHandlingIsOffByDefault() {
        // Our auth-server's settings: idtyp means nothing, names as they are
        Jwt token = token().claim("idtyp", "app").claim("roles", List.of("READER")).build();

        assertThat(names(converter.convert(token))).containsExactly("ROLE_READER");
    }

    @Test
    void withoutMappingNamesAreKeptAsTheyAre() {
        // Our auth-server's tokens: the default (empty) mapping changes nothing
        Jwt token = token().claim("scope", "orders.read").claim("roles", List.of("Orders.Reader")).build();

        assertThat(names(converter.convert(token))).containsExactlyInAnyOrder("SCOPE_orders.read", "ROLE_Orders.Reader");
    }

    @Test
    void entraPrincipalIsThePrefixedOidClaim() {
        Jwt token = token().claim("oid", "a48466a0-0000-0000-0000-000000000001").claim("roles", List.of("Orders.Reader")).build();

        // An ID is only unique within its issuer: "entra:" keeps Entra's IDs apart from any other issuer's
        assertThat(SecurityConfig.tokenAuthenticationConverter(ENTRA).convert(token).getName())
                .isEqualTo("entra:a48466a0-0000-0000-0000-000000000001");
        assertThat(SecurityConfig.tokenAuthenticationConverter(TrustedIssuersProperties.Issuer.passThrough())
                .convert(token).getName())
                .isEqualTo("paige");   // our auth-server: sub, no prefix
    }

    @Test
    void tokenWithoutThePrincipalClaimIsRejected() {
        Jwt token = token().claim("roles", List.of("Orders.Reader")).build();   // no oid

        assertThatThrownBy(() -> SecurityConfig.tokenAuthenticationConverter(ENTRA).convert(token))
                .isInstanceOf(InvalidBearerTokenException.class)
                .hasMessageContaining("'oid'");
    }

    private static Jwt.Builder token() {
        return Jwt.withTokenValue("token").header("alg", "RS256").subject("paige");
    }

    private static List<String> names(java.util.Collection<GrantedAuthority> authorities) {
        return authorities.stream().map(GrantedAuthority::getAuthority).toList();
    }
}
