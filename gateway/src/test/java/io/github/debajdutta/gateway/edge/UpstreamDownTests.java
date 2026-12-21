package io.github.debajdutta.gateway.edge;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * order-service is down (nothing listens on its port): the caller gets 503 Problem Details with {@code Retry-After},
 * and the body says nothing about what sits behind the gateway.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@AutoConfigureWebTestClient
@ExtendWith(OutputCaptureExtension.class)
class UpstreamDownTests {

	private static final String DOWN = StubOrderService.unusedUrl();

	@DynamicPropertySource
	static void routeToNowhere(DynamicPropertyRegistry registry) {
		registry.add("ORDER_SERVICE_URL", () -> DOWN);
	}

	@Autowired
	WebTestClient client;

	@Test
	void orderServiceDownIs503WithoutInternalDetails(CapturedOutput output) {
		String body = client.get().uri("/api/v1/orders").exchange()
				.expectStatus().isEqualTo(503)
				.expectHeader().valueEquals("Retry-After", "30")
				.expectHeader().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
				.expectBody(String.class).returnResult().getResponseBody();

		assertThat(body).contains("\"status\":503").contains("\"instance\":\"/api/v1/orders\"");
		String port = DOWN.substring(DOWN.lastIndexOf(':') + 1);
		assertThat(body).doesNotContain("127.0.0.1").doesNotContain("localhost").doesNotContain(port)
				.doesNotContainIgnoringCase("refused").doesNotContain("Exception");

		assertThat(output).contains("order-service not reachable (").contains("path=/api/v1/orders")
				.contains("-> 503").contains("GET /api/v1/orders -> 503");
	}
}
