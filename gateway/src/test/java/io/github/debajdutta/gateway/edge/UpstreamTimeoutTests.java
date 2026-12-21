package io.github.debajdutta.gateway.edge;

import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

import static org.assertj.core.api.Assertions.assertThat;

/** order-service answers too slowly: the gateway stops waiting at its response timeout and answers 504. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT,
		properties = "spring.cloud.gateway.server.webflux.httpclient.response-timeout=500ms")
@AutoConfigureWebTestClient
@ExtendWith(OutputCaptureExtension.class)
class UpstreamTimeoutTests {

	private static final StubOrderService SLOW = StubOrderService.startSlow(Duration.ofSeconds(3));

	@DynamicPropertySource
	static void routeToTheSlowStub(DynamicPropertyRegistry registry) {
		registry.add("ORDER_SERVICE_URL", SLOW::url);
	}

	@Autowired
	WebTestClient client;

	@Test
	void slowOrderServiceIs504ProblemDetails(CapturedOutput output) {
		String body = client.mutate().responseTimeout(Duration.ofSeconds(10)).build()
				.get().uri("/api/v1/orders").exchange()
				.expectStatus().isEqualTo(504)
				.expectBody(String.class).returnResult().getResponseBody();

		assertThat(body).contains("\"status\":504").doesNotContain("PT0.5S").doesNotContain("timeout:");
		assertThat(output).contains("order-service didn't answer in time").contains("GET /api/v1/orders -> 504");
	}
}
