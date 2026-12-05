package io.github.debajdutta.orderservice.security;

import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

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
    private static final TokenClaimsProperties ENTRA = new TokenClaimsProperties("oid",
            Map.of("Orders.Reader", "READER", "Orders.Writer", "WRITER", "Orders.Admin", "ADMIN"),
            Map.of("Orders.Read", "orders.read", "Orders.Write", "orders.write"));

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

    @Test
    void entraApplicationTokenHasRolesButNoScopes() {
        // Client Credentials: the app acts for itself, nothing is delegated, so there is no "scp"
        Jwt token = token().claim("roles", List.of("Orders.Reader")).build();

        assertThat(names(entra.convert(token))).containsExactly("ROLE_READER");
    }

    @Test
    void withoutMappingNamesAreKeptAsTheyAre() {
        // Our auth-server's tokens: the default (empty) mapping changes nothing
        Jwt token = token().claim("scope", "orders.read").claim("roles", List.of("Orders.Reader")).build();

        assertThat(names(converter.convert(token))).containsExactlyInAnyOrder("SCOPE_orders.read", "ROLE_Orders.Reader");
    }

    @Test
    void entraPrincipalIsTheOidClaim() {
        Jwt token = token().claim("oid", "a48466a0-0000-0000-0000-000000000001").claim("roles", List.of("Orders.Reader")).build();

        assertThat(SecurityConfig.tokenAuthenticationConverter(ENTRA).convert(token).getName())
                .isEqualTo("a48466a0-0000-0000-0000-000000000001");
        assertThat(SecurityConfig.tokenAuthenticationConverter(TokenClaimsProperties.defaults()).convert(token).getName())
                .isEqualTo("paige");   // sub
    }

    private static Jwt.Builder token() {
        return Jwt.withTokenValue("token").header("alg", "RS256").subject("paige");
    }

    private static List<String> names(java.util.Collection<GrantedAuthority> authorities) {
        return authorities.stream().map(GrantedAuthority::getAuthority).toList();
    }
}
