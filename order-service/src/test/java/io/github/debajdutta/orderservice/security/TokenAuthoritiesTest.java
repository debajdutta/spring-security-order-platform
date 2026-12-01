package io.github.debajdutta.orderservice.security;

import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Token claims → Spring authorities, without Spring context. */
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

    private static Jwt.Builder token() {
        return Jwt.withTokenValue("token").header("alg", "RS256").subject("paige");
    }

    private static List<String> names(java.util.Collection<GrantedAuthority> authorities) {
        return authorities.stream().map(GrantedAuthority::getAuthority).toList();
    }
}
