package io.github.debajdutta.gateway.edge;

import java.util.UUID;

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
 * The gateway in front of a stand-in order-service ({@link StubOrderService}): what is forwarded, what isn't, and
 * what the gateway answers itself. A real gateway on a random port; no auth-server, no order-service needed.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@AutoConfigureWebTestClient
@ExtendWith(OutputCaptureExtension.class)
class GatewayRoutingTests {

	private static final StubOrderService ORDER_SERVICE = StubOrderService.start();

	@DynamicPropertySource
	static void routeToTheStub(DynamicPropertyRegistry registry) {
		registry.add("ORDER_SERVICE_URL", ORDER_SERVICE::url);
	}

	@Autowired
	WebTestClient client;

	@Test
	void forwardsApiCallsWithPathQueryAndTokenUnchanged() {
		String requestId = client.get().uri("/api/v1/orders?size=20")
				.header("Authorization", "Bearer test-token")
				.exchange()
				.expectStatus().isOk()
				.expectBody().json("{\"ok\":true}")
				.returnResult().getResponseHeaders().getFirst("X-Request-Id");

		StubOrderService.Received received = ORDER_SERVICE.last();
		assertThat(received.path()).isEqualTo("/api/v1/orders");
		assertThat(received.query()).isEqualTo("size=20");
		assertThat(received.header("Authorization")).isEqualTo("Bearer test-token");
		// The same request id reaches order-service and comes back to the caller
		assertThat(received.header("X-request-id")).isEqualTo(requestId);
		assertThat(UUID.fromString(requestId)).isNotNull();
	}

	@Test
	void requestIdFromTheClientIsReplaced() {
		client.get().uri("/api/v1/orders").header("X-Request-Id", "chosen-by-client").exchange().expectStatus().isOk();

		assertThat(ORDER_SERVICE.last().header("X-request-id")).isNotEqualTo("chosen-by-client");
	}

	@Test
	void forwardedHeadersFromTheClientAreNotPassedOn() {
		client.get().uri("/api/v1/orders")
				.header("X-Forwarded-For", "6.6.6.6")
				.header("X-Forwarded-Host", "evil.example")
				.header("Forwarded", "for=6.6.6.6;host=evil.example")
				.exchange()
				.expectStatus().isOk();

		StubOrderService.Received received = ORDER_SERVICE.last();
		assertThat(received.header("X-forwarded-for")).isNull();
		assertThat(received.header("X-forwarded-host")).isNull();
		assertThat(received.header("Forwarded")).isNull();
	}

	@Test
	void unknownPathIs404ProblemDetailsAndNothingIsForwarded() {
		int before = ORDER_SERVICE.calls();

		client.get().uri("/internal/admin").exchange()
				.expectStatus().isNotFound()
				.expectHeader().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
				.expectHeader().exists("X-Request-Id")
				.expectBody()
				.jsonPath("$.status").isEqualTo(404)
				.jsonPath("$.instance").isEqualTo("/internal/admin")
				.jsonPath("$.requestId").exists();

		assertThat(ORDER_SERVICE.calls()).isEqualTo(before);
	}

	@Test
	void withoutTheEntraProfileStateChangingCallsPassWithTheirOwnToken() {
		// No sign-in, so no session to forge requests with: no CSRF token, no login form, no generated password
		client.post().uri("/api/v1/orders").header("Authorization", "Bearer test-token")
				.exchange().expectStatus().isOk();

		assertThat(ORDER_SERVICE.last().method()).isEqualTo("POST");
		assertThat(ORDER_SERVICE.last().header("Authorization")).isEqualTo("Bearer test-token");
	}

	@Test
	void withoutTheEntraProfileThereIsNoSignIn() {
		client.get().uri("/oauth2/authorization/entra").exchange().expectStatus().isNotFound();
		client.get().uri("/login").exchange().expectStatus().isNotFound();
	}

	@Test
	void onlyHealthIsExposedNotTheGatewayEndpoint() {
		client.get().uri("/actuator/health").exchange().expectStatus().isOk();
		// /actuator/gateway can list and change routes (CVE-2022-22947): must not exist
		client.get().uri("/actuator/gateway/routes").exchange().expectStatus().isNotFound();
	}

	@Test
	void accessLogHasPathStatusRouteAndRequestIdButNoQueryOrToken(CapturedOutput output) {
		client.get().uri("/api/v1/orders?customer=Jane").header("Authorization", "Bearer test-token")
				.exchange().expectStatus().isOk();

		assertThat(output).contains("GET /api/v1/orders -> 200").contains("route=orders user=- request=");
		assertThat(output.getOut().lines().filter(line -> line.contains("GET /api/v1/orders ->")))
				.noneMatch(line -> line.contains("Jane") || line.contains("customer=") || line.contains("test-token"));
	}

	@Test
	void unknownPathIsLoggedWithoutRoute(CapturedOutput output) {
		client.get().uri("/internal/admin").exchange().expectStatus().isNotFound();

		assertThat(output).contains("GET /internal/admin -> 404").contains("route=-");
	}
}
