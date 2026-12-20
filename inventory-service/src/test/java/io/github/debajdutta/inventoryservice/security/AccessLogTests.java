package io.github.debajdutta.inventoryservice.security;

import java.util.List;

import io.github.debajdutta.inventoryservice.support.TestPki;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.x509;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** One line per request: path (not the query string), status, the calling workload and client by their ids. */
@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class AccessLogTests {

	@Autowired
	MockMvc mvc;

	@Test
	void logsPathStatusAndClient(CapturedOutput output) throws Exception {
		mvc.perform(get("/api/v1/stock").param("product", "Webcam 1080p")
						.with(x509(TestPki.get().orderService().certificate()))
						.with(jwt().jwt(t -> t.subject("order-service").claim("client_id", "order-service")
										.claim("scope", "inventory.read").claim("aud", List.of("inventory-service")))
								.authorities(new InventoryTokenAuthorities())))
				.andExpect(status().isOk());

		assertThat(output).contains("GET /api/v1/stock -> 200")
				.contains("workload=order-service client=order-service sub=order-service scopes=[inventory.read]")
				.doesNotContain("product=Webcam")      // the query string is input: not logged
				.doesNotContain("?product");
	}

	@Test
	void logsWhyARequestWasRejected(CapturedOutput output) throws Exception {
		mvc.perform(get("/api/v1/stock").param("product", "Webcam 1080p")
				.with(x509(TestPki.get().orderService().certificate()))).andExpect(status().isUnauthorized());
		assertThat(output).contains("GET /api/v1/stock -> 401").contains("workload=order-service client=-");
	}

	@Test
	void logsAWorkloadThatIsNotAllowed(CapturedOutput output) throws Exception {
		mvc.perform(get("/api/v1/stock").param("product", "Webcam 1080p")
				.with(x509(TestPki.get().reportingService().certificate()))).andExpect(status().isForbidden());
		assertThat(output).contains("Client certificate not allowed: workload=reporting-service path=/api/v1/stock")
				.contains("GET /api/v1/stock -> 403").contains("workload=reporting-service client=-");
	}
}
