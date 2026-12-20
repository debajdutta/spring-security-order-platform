package io.github.debajdutta.inventoryservice.security;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The checks after the signature ({@link SecurityConfig#tokenValidator}): the right issuer, not expired, and issued
 * FOR inventory-service. A token for order-service (a user's order token) must fail here even though our own
 * auth-server signed it.
 */
class TokenValidatorTests {

	private static final String ISSUER = "http://localhost:9000";

	private final OAuth2TokenValidator<Jwt> validator = SecurityConfig.tokenValidator(ISSUER, "inventory-service");

	@Test
	void acceptsATokenForInventoryService() {
		assertThat(validator.validate(token(ISSUER, List.of("inventory-service"), Instant.now().plusSeconds(300)))
				.hasErrors()).isFalse();
	}

	@Test
	void rejectsATokenForOrderService() {
		assertThat(validator.validate(token(ISSUER, List.of("order-service"), Instant.now().plusSeconds(300)))
				.hasErrors()).isTrue();
	}

	@Test
	void rejectsATokenWithoutAudience() {
		assertThat(validator.validate(token(ISSUER, null, Instant.now().plusSeconds(300))).hasErrors()).isTrue();
	}

	@Test
	void rejectsAnotherIssuer() {
		assertThat(validator.validate(token("https://evil.example", List.of("inventory-service"),
				Instant.now().plusSeconds(300))).hasErrors()).isTrue();
	}

	@Test
	void rejectsAnExpiredToken() {
		assertThat(validator.validate(token(ISSUER, List.of("inventory-service"), Instant.now().minusSeconds(120)))
				.hasErrors()).isTrue();
	}

	private static Jwt token(String issuer, List<String> audience, Instant expiresAt) {
		Jwt.Builder builder = Jwt.withTokenValue("token").header("alg", "RS256")
				.issuer(issuer).subject("order-service")
				.issuedAt(expiresAt.minusSeconds(300)).expiresAt(expiresAt);
		if (audience != null) {
			builder.audience(audience);
		}
		return builder.build();
	}
}
