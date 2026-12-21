package io.github.debajdutta.gateway;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * The platform's front door (north-south): browsers and API clients call the gateway, which routes {@code /api/**}
 * to order-service. Routing, timeouts, safe error answers and an access log live here; who may do what is still
 * decided by order-service, which checks every token (defence in depth). Service-to-service calls (order-service to
 * inventory-service) don't pass through the gateway.
 */
@SpringBootApplication
public class GatewayApplication {

	public static void main(String[] args) {
		SpringApplication.run(GatewayApplication.class, args);
	}
}
