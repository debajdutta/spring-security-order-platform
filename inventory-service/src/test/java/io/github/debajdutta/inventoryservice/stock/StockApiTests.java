package io.github.debajdutta.inventoryservice.stock;

import java.util.List;

import io.github.debajdutta.inventoryservice.security.InventoryTokenAuthorities;
import io.github.debajdutta.inventoryservice.support.TestPki;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.x509;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The stock API and who may use it. Requests carry ready-made tokens ({@code jwt()}) and the caller's client
 * certificate ({@code x509()}, as the TLS layer would pass it on). Signature, issuer and audience are checked by the
 * decoder, tested separately (security/TokenValidatorTests, and end to end over real TLS in
 * security/MtlsHandshakeTests); here, what the rights and the workload allow.
 */
@SpringBootTest
@AutoConfigureMockMvc
class StockApiTests {

	@Autowired
	MockMvc mvc;

	@Test
	void orderServiceReadsStock() throws Exception {
		mvc.perform(get("/api/v1/stock").param("product", "wireless mouse").with(orderService()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.product").value("Wireless Mouse"))   // found case-insensitively
				.andExpect(jsonPath("$.quantity").value(120));
	}

	@Test
	void soldOutProductHasZero() throws Exception {
		mvc.perform(get("/api/v1/stock").param("product", "Standing Desk").with(orderService()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.quantity").value(0));
	}

	@Test
	void unknownProductIs404() throws Exception {
		mvc.perform(get("/api/v1/stock").param("product", "Time Machine").with(orderService()))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.title").value("Product not found"));
	}

	@Test
	void productIsRequired() throws Exception {
		mvc.perform(get("/api/v1/stock").with(orderService())).andExpect(status().isBadRequest());
	}

	@Test
	void noTokenIs401WithBearerChallenge() throws Exception {
		mvc.perform(get("/api/v1/stock").param("product", "Desk Lamp").with(orderServiceCertificate()))
				.andExpect(status().isUnauthorized())
				.andExpect(header().string("WWW-Authenticate", org.hamcrest.Matchers.startsWith("Bearer")))
				.andExpect(jsonPath("$.status").value(401));
	}

	@Test
	void tokenWithoutTheInventoryScopeIs403() throws Exception {
		RequestPostProcessor ordersOnly = token("order-batch", "orders.read", List.of("READER"));
		mvc.perform(get("/api/v1/stock").param("product", "Desk Lamp").with(ordersOnly))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.status").value(403));
	}

	@Test
	void orderServiceMayNotChangeStock() throws Exception {
		mvc.perform(put("/api/v1/stock").with(orderService())
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"product\":\"Desk Lamp\",\"quantity\":0}"))
				.andExpect(status().isForbidden());
	}

	@Test
	void writeScopeWithoutAdminRoleMayNotChangeStock() throws Exception {
		mvc.perform(put("/api/v1/stock").with(token("some-app", "inventory.write", List.of()))
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"product\":\"Desk Lamp\",\"quantity\":0}"))
				.andExpect(status().isForbidden());
	}

	@Test
	void adminWithWriteScopeChangesStock() throws Exception {
		RequestPostProcessor admin = token("stock-admin", "inventory.read inventory.write", List.of("ADMIN"));
		mvc.perform(put("/api/v1/stock").with(admin)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"product\":\"desk lamp\",\"quantity\":7}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.product").value("Desk Lamp"))
				.andExpect(jsonPath("$.quantity").value(7));
		mvc.perform(put("/api/v1/stock").with(admin)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"product\":\"Desk Lamp\",\"quantity\":-1}"))
				.andExpect(status().isBadRequest());
		mvc.perform(put("/api/v1/stock").with(admin)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"product\":\"Time Machine\",\"quantity\":1}"))
				.andExpect(status().isNotFound());
	}

	@Test
	void healthNeedsNoToken() throws Exception {
		mvc.perform(get("/actuator/health").with(orderServiceCertificate())).andExpect(status().isOk());
	}

	@Test
	void validTokenWithoutClientCertificateIs403() throws Exception {
		mvc.perform(get("/api/v1/stock").param("product", "Desk Lamp")
						.with(jwt().jwt(t -> t.subject("order-service").claim("scope", "inventory.read"))))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.detail").value("A client certificate from the platform CA is required."));
	}

	@Test
	void workloadNotOnTheListIs403EvenWithAValidToken() throws Exception {
		mvc.perform(get("/api/v1/stock").param("product", "Desk Lamp")
						.with(x509(TestPki.get().reportingService().certificate()))
						.with(jwt().jwt(t -> t.subject("order-service").claim("scope", "inventory.read"))))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.detail").value("This workload is not allowed to call inventory-service."));
	}

	/** order-service's token as the auth-server issues it: Client Credentials, scope inventory.read, no roles. */
	static RequestPostProcessor orderService() {
		return token("order-service", "inventory.read", List.of());
	}

	/** A token with these rights, sent over a connection with order-service's client certificate. */
	static RequestPostProcessor token(String client, String scope, List<String> roles) {
		RequestPostProcessor token = jwt().jwt(t -> t.subject(client).claim("client_id", client).claim("scope", scope)
						.claim("aud", List.of("inventory-service")).claim("roles", roles))
				.authorities(new InventoryTokenAuthorities());
		return request -> token.postProcessRequest(orderServiceCertificate().postProcessRequest(request));
	}

	/** The client certificate the TLS layer verified (the workload order-service, from our CA). */
	static RequestPostProcessor orderServiceCertificate() {
		return x509(TestPki.get().orderService().certificate());
	}
}
