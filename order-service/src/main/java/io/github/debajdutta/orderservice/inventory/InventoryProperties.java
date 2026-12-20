package io.github.debajdutta.orderservice.inventory;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Where inventory-service is and how long to wait for it ({@code app.inventory.*}).
 *
 * @param baseUrl                {@code http://localhost:8082} by default ({@code INVENTORY_BASE_URL})
 * @param clientRegistrationId   which {@code spring.security.oauth2.client.registration.*} gives the token
 * @param connectTimeout         time to open the connection (inventory down: refused at once; host unreachable: this)
 * @param readTimeout            time to wait for the answer once connected
 */
@ConfigurationProperties("app.inventory")
public record InventoryProperties(
        String baseUrl,
        @DefaultValue("inventory") String clientRegistrationId,
        @DefaultValue("2s") Duration connectTimeout,
        @DefaultValue("3s") Duration readTimeout) {
}
