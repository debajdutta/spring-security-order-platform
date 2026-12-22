package io.github.debajdutta.gateway.bff;

import io.github.debajdutta.gateway.edge.StubOrderService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Absolute session lifetime (bff/SessionLifetimeFilter), with 2 seconds instead of 8 hours: a session ends when it
 * is that old, even though it was used all the time (the idle timeout of 30 minutes never applies here).
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = "app.bff.session.absolute-timeout=2s")
@AutoConfigureWebTestClient
@ActiveProfiles("entra")
@ExtendWith(OutputCaptureExtension.class)
class SessionLifetimeTests {

	private static final StubEntra ENTRA = StubEntra.start();

	private static final StubOrderService ORDER_SERVICE = StubOrderService.start();

	private static final TestCertificate GATEWAY_CERTIFICATE = TestCertificate.gateway();

	@DynamicPropertySource
	static void stubs(DynamicPropertyRegistry registry) {
		registry.add("ENTRA_ISSUER_URI", ENTRA::issuer);
		registry.add("ENTRA_GATEWAY_CLIENT_ID", () -> StubEntra.CLIENT_ID);
		registry.add("ENTRA_API_SCOPE_PREFIX", () -> "api://order-service-api");
		registry.add("CERTS_DIR", GATEWAY_CERTIFICATE::dir);
		registry.add("ORDER_SERVICE_URL", ORDER_SERVICE::url);
	}

	@Autowired
	WebTestClient client;

	@Test
	void sessionEndsWhenItReachesItsAbsoluteLifetime(CapturedOutput output) throws Exception {
		String session = TestBrowser.signIn(client, ENTRA);
		client.get().uri("/api/v1/me").cookie("SESSION", session).exchange().expectStatus().isOk();
		assertThat(ORDER_SERVICE.last().header("Authorization")).startsWith("Bearer ");

		Thread.sleep(2_200);

		client.get().uri("/api/v1/me").cookie("SESSION", session).exchange().expectStatus().isOk();
		assertThat(ORDER_SERVICE.last().header("Authorization")).isNull(); // the real order-service: 401
		assertThat(output).contains("Session ended: older than PT2S user=entra:" + StubEntra.USER_OID);
	}
}
