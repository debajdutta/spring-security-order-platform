package io.github.debajdutta.inventoryservice;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * inventory-service: how many of each product are in stock. Called by order-service before it creates an order,
 * with order-service's own access token (Client Credentials), never with a user's token. Phase 7 of
 * spring-security-order-platform: service-to-service security.
 */
@SpringBootApplication
public class InventoryServiceApplication {

	public static void main(String[] args) {
		SpringApplication.run(InventoryServiceApplication.class, args);
	}
}
