package io.github.debajdutta.orderservice.security;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The checks behind the signature that order-service owns (see {@link IssuerJwtDecoders#tokenValidator}): the issuer
 * and, above all, the audience. Spring Security checks expiry and {@code typ} by default, but not the audience: a token
 * our auth-server signed for another API (e.g. order-service's own inventory token) must still get 401 here.
 * Tokens are built directly (no signing): the signature is the library's job, these rules are ours.
 */
class IssuerTokenValidatorTest {

    private static final String AUTH_SERVER = "http://localhost:9000";
    private static final String ENTRA = "https://login.microsoftonline.com/tenant-id/v2.0";

    private final OAuth2TokenValidator<Jwt> authServer = IssuerJwtDecoders.tokenValidator(
            new TrustedIssuersProperties.Issuer(AUTH_SERVER, "order-service", "sub", "", Map.of(), Map.of(), null));
    private final OAuth2TokenValidator<Jwt> entra = IssuerJwtDecoders.tokenValidator(
            new TrustedIssuersProperties.Issuer(ENTRA, "api-client-id", "oid", "entra:", Map.of(), Map.of(), null));

    @Test
    void acceptsATokenForOrderService() {
        assertThat(authServer.validate(token(AUTH_SERVER, List.of("order-service"), inFiveMinutes())).hasErrors()).isFalse();
    }

    @Test
    void rejectsATokenForAnotherApi() {
        // e.g. order-service's own Client Credentials token for inventory-service: same issuer, other audience
        assertThat(authServer.validate(token(AUTH_SERVER, List.of("inventory-service"), inFiveMinutes())).hasErrors()).isTrue();
    }

    @Test
    void rejectsATokenWithoutAudience() {
        assertThat(authServer.validate(token(AUTH_SERVER, null, inFiveMinutes())).hasErrors()).isTrue();
    }

    @Test
    void rejectsATokenFromAnotherIssuer() {
        assertThat(authServer.validate(token(ENTRA, List.of("order-service"), inFiveMinutes())).hasErrors()).isTrue();
    }

    @Test
    void rejectsAnExpiredToken() {
        assertThat(authServer.validate(token(AUTH_SERVER, List.of("order-service"), Instant.now().minusSeconds(120)))
                .hasErrors()).isTrue();
    }

    @Test
    void eachIssuerHasItsOwnAudience() {
        // Entra tokens for this API carry its client ID as aud; our auth-server's audience means nothing there
        assertThat(entra.validate(token(ENTRA, List.of("api-client-id"), inFiveMinutes())).hasErrors()).isFalse();
        assertThat(entra.validate(token(ENTRA, List.of("order-service"), inFiveMinutes())).hasErrors()).isTrue();
    }

    private static Instant inFiveMinutes() {
        return Instant.now().plusSeconds(300);
    }

    private static Jwt token(String issuer, List<String> audience, Instant expiresAt) {
        Jwt.Builder builder = Jwt.withTokenValue("token").header("alg", "RS256")
                .issuer(issuer).subject("someone")
                .issuedAt(expiresAt.minusSeconds(300)).expiresAt(expiresAt);
        if (audience != null) {
            builder.audience(audience);
        }
        return builder.build();
    }
}
