package io.github.debajdutta.gateway.bff;

import java.time.Duration;
import java.util.Map;

import com.nimbusds.jwt.SignedJWT;
import io.github.debajdutta.gateway.edge.StubOrderService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseCookie;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.EntityExchangeResult;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.web.server.WebSession;
import org.springframework.web.server.session.DefaultWebSessionManager;
import org.springframework.web.server.session.WebSessionManager;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Profile {@code entra}, after sign-in: logout (gateway session and Entra session), the CSRF token as a cookie for the
 * browser app, cookie attributes, idle timeout, no redirect for API calls, no CORS. Same stand-ins as
 * {@link SignInFlowTests}; the absolute session lifetime is in {@link SessionLifetimeTests} (it needs a short value).
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@AutoConfigureWebTestClient
@ActiveProfiles("entra")
@ExtendWith(OutputCaptureExtension.class)
class BffHardeningTests {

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

	@Autowired
	WebSessionManager sessions;

	// ---------- CSRF token as a cookie (Angular: XSRF-TOKEN cookie -> X-XSRF-TOKEN header) ----------

	@Test
	void sessionRequestsGetAReadableCsrfCookie() {
		String session = TestBrowser.signIn(client, ENTRA);

		ResponseCookie xsrf = csrfCookie(session);

		assertThat(xsrf.getValue()).isNotBlank();
		assertThat(xsrf.isHttpOnly()).isFalse(); // the app's JavaScript must read it
		assertThat(xsrf.getSameSite()).isEqualTo("Strict");
		assertThat(xsrf.getPath()).isEqualTo("/");
	}

	@Test
	void postWithTheCsrfHeaderMatchingTheCookieIsForwarded() {
		String session = TestBrowser.signIn(client, ENTRA);
		String xsrf = csrfCookie(session).getValue();

		client.post().uri("/api/v1/orders").cookie("SESSION", session).cookie("XSRF-TOKEN", xsrf)
				.header("X-XSRF-TOKEN", xsrf).exchange().expectStatus().isOk();

		assertThat(ORDER_SERVICE.last().method()).isEqualTo("POST");
		assertThat(ORDER_SERVICE.last().header("Authorization")).startsWith("Bearer stub-access-token-");
	}

	@Test
	void postWithAWrongCsrfHeaderIsRefused() {
		String session = TestBrowser.signIn(client, ENTRA);
		String xsrf = csrfCookie(session).getValue();
		int callsBefore = ORDER_SERVICE.calls();

		client.post().uri("/api/v1/orders").cookie("SESSION", session).cookie("XSRF-TOKEN", xsrf)
				.header("X-XSRF-TOKEN", "guessed-by-another-site").exchange().expectStatus().isForbidden();

		assertThat(ORDER_SERVICE.calls()).isEqualTo(callsBefore);
	}

	// ---------- Logout ----------

	@Test
	void logoutEndsTheGatewaySessionAndRedirectsToEntrasEndSession(CapturedOutput output) throws Exception {
		String session = TestBrowser.signIn(client, ENTRA);
		String xsrf = csrfCookie(session).getValue();

		EntityExchangeResult<byte[]> logout = client.post().uri("/logout").cookie("SESSION", session)
				.cookie("XSRF-TOKEN", xsrf).header("X-XSRF-TOKEN", xsrf).exchange()
				.expectStatus().isFound().expectBody().returnResult();

		// OIDC RP-Initiated Logout: Entra's end_session_endpoint, which session, where to come back to
		var location = logout.getResponseHeaders().getLocation();
		assertThat(location.getPath()).isEqualTo("/tenant/oauth2/v2.0/logout");
		Map<String, String> query = TestBrowser.query(location);
		assertThat(query.get("post_logout_redirect_uri")).endsWith(SignedOutPage.PATH);
		assertThat(SignedJWT.parse(query.get("id_token_hint")).getJWTClaimsSet().getClaim("oid"))
				.isEqualTo(StubEntra.USER_OID);
		// The browser's cookies are cleared ...
		assertThat(logout.getResponseCookies().getFirst("SESSION").getMaxAge()).isEqualTo(Duration.ZERO);
		assertThat(logout.getResponseCookies().getFirst("XSRF-TOKEN").getMaxAge()).isEqualTo(Duration.ZERO);
		assertThat(output).contains("Signed out: user=entra:" + StubEntra.USER_OID);

		// ... and the old session cookie is worth nothing: the tokens were in the session
		client.get().uri("/api/v1/me").cookie("SESSION", session).exchange().expectStatus().isOk();
		assertThat(ORDER_SERVICE.last().header("Authorization")).isNull();
	}

	@Test
	void logoutWithoutTheCsrfTokenIsRefused() {
		String session = TestBrowser.signIn(client, ENTRA);

		client.post().uri("/logout").cookie("SESSION", session).exchange().expectStatus().isForbidden();

		// Still signed in: a forged logout from another site does nothing
		client.get().uri("/api/v1/me").cookie("SESSION", session).exchange().expectStatus().isOk();
		assertThat(ORDER_SERVICE.last().header("Authorization")).startsWith("Bearer stub-access-token-");
	}

	@Test
	void signedOutPageIsServedByTheGatewayItself() {
		int callsBefore = ORDER_SERVICE.calls();

		client.get().uri(SignedOutPage.PATH).exchange()
				.expectStatus().isOk()
				.expectHeader().contentTypeCompatibleWith(MediaType.TEXT_HTML)
				.expectBody(String.class).value(html -> assertThat(html).contains("Signed out"));

		assertThat(ORDER_SERVICE.calls()).isEqualTo(callsBefore);
	}

	// ---------- Session cookie and lifetime ----------

	@Test
	void sessionCookieIsHttpOnlyAndSameSiteLax() {
		EntityExchangeResult<Void> start = client.get().uri("/oauth2/authorization/entra").exchange()
				.expectStatus().isFound().expectBody().isEmpty();

		ResponseCookie session = TestBrowser.cookie(start, "SESSION");
		assertThat(session.isHttpOnly()).isTrue();
		// Lax, not Strict: Entra's redirect back is a cross-site navigation and must carry the cookie
		assertThat(session.getSameSite()).isEqualTo("Lax");
		assertThat(session.isSecure()).isFalse(); // local http; COOKIE_SECURE=true behind HTTPS
	}

	@Test
	void idleSessionsEndAfter30Minutes() {
		WebSession session = ((DefaultWebSessionManager) sessions).getSessionStore().createWebSession().block();

		assertThat(session.getMaxIdleTime()).isEqualTo(Duration.ofMinutes(30));
	}

	// ---------- API calls: no redirect, no CORS ----------

	@Test
	void apiCallWithoutSessionIsNotRedirectedToSignIn() {
		client.get().uri("/api/v1/orders").exchange()
				.expectStatus().isOk() // the stand-in answers; the real order-service answers 401
				.expectHeader().doesNotExist(HttpHeaders.LOCATION);

		assertThat(ORDER_SERVICE.last().header("Authorization")).isNull();
	}

	@Test
	void corsPreflightFromAnotherOriginIsNotAllowed() {
		client.options().uri("/api/v1/orders")
				.header(HttpHeaders.ORIGIN, "https://evil.example")
				.header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST")
				.header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "X-XSRF-TOKEN")
				.exchange()
				.expectHeader().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN)
				.expectHeader().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS);
	}

	@Test
	void crossOriginReadsAreNotAllowed() {
		String session = TestBrowser.signIn(client, ENTRA);

		client.get().uri("/api/v1/me").cookie("SESSION", session).header(HttpHeaders.ORIGIN, "https://evil.example")
				.exchange()
				.expectHeader().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN)
				.expectHeader().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS);
	}

	/** The first answer with a session sets the CSRF cookie (bff/CsrfCookieFilter). */
	private ResponseCookie csrfCookie(String session) {
		EntityExchangeResult<byte[]> result = client.get().uri("/api/v1/me").cookie("SESSION", session).exchange()
				.expectStatus().isOk().expectBody().returnResult();
		return TestBrowser.cookie(result, "XSRF-TOKEN");
	}
}
