package io.github.debajdutta.inventoryservice.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The one token issuer this service trusts, and the audience its tokens must carry.
 *
 * @param issuerUri the auth-server ({@code app.security.issuer-uri}, default {@code http://localhost:9000})
 * @param audience  {@code app.security.audience}: {@code inventory-service}
 */
@ConfigurationProperties("app.security")
public record InventorySecurityProperties(String issuerUri, String audience) {

	public InventorySecurityProperties {
		if (issuerUri == null || issuerUri.isBlank() || audience == null || audience.isBlank()) {
			throw new IllegalStateException("app.security.issuer-uri and app.security.audience must be set");
		}
	}
}
