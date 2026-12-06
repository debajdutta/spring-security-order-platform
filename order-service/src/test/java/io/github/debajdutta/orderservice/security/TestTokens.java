package io.github.debajdutta.orderservice.security;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * Token strings for tests that send a real "Authorization: Bearer ..." header.
 * <p>
 * The API reads a token's {@code iss} before verifying it, to choose the trusted issuer
 * ({@link org.springframework.security.oauth2.server.resource.authentication.JwtIssuerAuthenticationManagerResolver}),
 * so a test token must at least be a readable JWT with an {@code iss}. The signature is a dummy: verification is done by
 * the mocked {@link IssuerJwtDecoders}, which returns the claims the test prepared.
 */
final class TestTokens {

    private TestTokens() {
    }

    /** Matches the trusted issuer with this name (null-safe: Mockito also tries matchers with null while stubbing). */
    static TrustedIssuersProperties.Named issuerNamed(String name) {
        return org.mockito.ArgumentMatchers.argThat(issuer -> issuer != null && name.equals(issuer.name()));
    }

    /** header.payload.signature with this {@code iss} and a {@code jti} that makes each token string unique. */
    static String jwt(String issuer, String id) {
        return unsignedJwt("{\"alg\":\"RS256\",\"kid\":\"test-key\"}",
                "{\"iss\":\"" + issuer + "\",\"jti\":\"" + id + "\"}");
    }

    /** header.payload.signature from raw JSON, with a dummy signature: readable, but would never verify. */
    static String unsignedJwt(String headerJson, String payloadJson) {
        Base64.Encoder b64 = Base64.getUrlEncoder().withoutPadding();
        return b64.encodeToString(headerJson.getBytes(StandardCharsets.UTF_8)) + "."
                + b64.encodeToString(payloadJson.getBytes(StandardCharsets.UTF_8)) + "."
                + b64.encodeToString("signature".getBytes(StandardCharsets.UTF_8));
    }
}
