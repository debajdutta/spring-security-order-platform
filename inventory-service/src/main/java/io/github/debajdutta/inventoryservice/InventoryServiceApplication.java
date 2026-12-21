package io.github.debajdutta.inventoryservice;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * inventory-service: how many of each product are in stock. Called by order-service before it creates an order,
 * with order-service's own access token (Client Credentials), never with a user's token, over mutual TLS.
 */
@SpringBootApplication
public class InventoryServiceApplication {

	public static void main(String[] args) {
		SpringApplication.run(InventoryServiceApplication.class, args);
	}
}
