package io.github.debajdutta.orderservice.security;

import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtDecoders;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.SupplierJwtDecoder;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Verifies a token with the settings of the trusted issuer it came from: signature with that issuer's keys, then
 * {@code iss}, {@code exp} / {@code nbf} and {@code aud} (must contain the audience configured for this API).
 * <p>
 * One {@link JwtDecoder} per issuer, created on first use and kept. Each one finds its keys lazily: on the first
 * token from that issuer it reads {@code <issuer-uri>/.well-known/openid-configuration} (or the OAuth server metadata,
 * RFC 8414), downloads the public keys (JWKS) and caches them, so the service starts even when an issuer is down,
 * and one issuer being unreachable only fails that issuer's callers. Spring Boot does the same for a single issuer
 * ({@code spring.security.oauth2.resourceserver.jwt.issuer-uri}); with several issuers we build it per issuer.
 * <p>
 * A separate bean so tests can replace it (they hand Spring ready-made tokens instead of signing real ones).
 */
@Component
public class IssuerJwtDecoders {

    private final Map<String, JwtDecoder> decoders = new ConcurrentHashMap<>();

    /** Verifies {@code token} as a token of the trusted issuer {@code issuer}; throws if it isn't valid. */
    public Jwt decode(TrustedIssuersProperties.Named issuer, String token) {
        return decoders.computeIfAbsent(issuer.name(), name -> create(issuer.settings())).decode(token);
    }

    private static JwtDecoder create(TrustedIssuersProperties.Issuer issuer) {
        return new SupplierJwtDecoder(() -> {
            NimbusJwtDecoder decoder = JwtDecoders.fromIssuerLocation(issuer.issuerUri());
            decoder.setJwtValidator(tokenValidator(issuer));
            return decoder;
        });
    }

    /**
     * The checks after the signature, for one issuer: Spring's defaults ({@code typ}, {@code exp}/{@code nbf} with 60 s
     * skew, a certificate binding if the token has one), the issuer's {@code iss}, and the audience this API expects
     * from that issuer. The audience check is ours: Spring doesn't add it. Package-private so
     * {@code IssuerTokenValidatorTest} tests exactly what the decoders use.
     */
    static OAuth2TokenValidator<Jwt> tokenValidator(TrustedIssuersProperties.Issuer issuer) {
        OAuth2TokenValidator<Jwt> audience = new JwtClaimValidator<List<String>>("aud",
                aud -> aud != null && aud.contains(issuer.audience()));
        return new DelegatingOAuth2TokenValidator<>(JwtValidators.createDefaultWithIssuer(issuer.issuerUri()), audience);
    }
}
