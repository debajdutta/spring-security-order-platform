package io.github.debajdutta.gateway.bff;

import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

import com.nimbusds.jose.crypto.RSASSAVerifier;
import com.nimbusds.jose.util.Base64URL;
import com.nimbusds.jwt.SignedJWT;
import io.github.debajdutta.gateway.edge.StubOrderService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient;
import org.springframework.http.ResponseCookie;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.EntityExchangeResult;
import org.springframework.test.web.reactive.server.WebTestClient;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Profile {@code entra}: the browser signs in at the gateway, the gateway keeps the tokens and adds the access token to
 * API calls. A stand-in Entra ({@link StubEntra}) and a stand-in order-service ({@link StubOrderService}); the test
 * plays the browser: it follows the gateway's redirect to "Entra" and comes back with a code, as Entra would send it.
 * <p>
 * What is checked, step by step: the authorization request (state, nonce, PKCE S256), the code exchange (a client
 * assertion signed with the gateway's certificate key, the PKCE verifier, no secret), a new session ID after sign-in,
 * the token relay (only for requests without their own Authorization header), refresh, CSRF for session requests
 * only, failed sign-ins, and that no token or code reaches the log.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@AutoConfigureWebTestClient
@ActiveProfiles("entra")
@ExtendWith(OutputCaptureExtension.class)
class SignInFlowTests {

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

	@BeforeEach
	void resetEntra() {
		ENTRA.reset();
	}

	// ---------- Sign-in ----------

	@Test
	void signInStartsWithStateNonceAndPkce() {
		EntityExchangeResult<Void> start = client.get().uri("/oauth2/authorization/entra").exchange()
				.expectStatus().isFound().expectBody().isEmpty();

		URI authorize = start.getResponseHeaders().getLocation();
		Map<String, String> query = query(authorize);
		assertThat(authorize.getPath()).isEqualTo("/tenant/oauth2/v2.0/authorize");
		assertThat(query).containsEntry("response_type", "code").containsEntry("client_id", StubEntra.CLIENT_ID)
				.containsEntry("code_challenge_method", "S256").containsKeys("state", "nonce", "code_challenge");
		assertThat(query.get("redirect_uri")).endsWith("/login/oauth2/code/entra");
		assertThat(query.get("scope").split(" ")).contains("openid", "offline_access",
				"api://order-service-api/Orders.Read", "api://order-service-api/Orders.Write");
	}

	@Test
	void signInExchangesTheCodeWithAClientAssertionAndThePkceVerifier() throws Exception {
		SignIn signIn = signIn();

		Map<String, String> tokenRequest = ENTRA.tokenRequests().get(0);
		assertThat(tokenRequest).containsEntry("grant_type", "authorization_code").containsEntry("code", signIn.code)
				.containsEntry("client_id", StubEntra.CLIENT_ID)
				.containsEntry("client_assertion_type", "urn:ietf:params:oauth:client-assertion-type:jwt-bearer")
				.doesNotContainKey("client_secret");
		// PKCE: the verifier belongs to the challenge sent with the authorization request
		assertThat(s256(tokenRequest.get("code_verifier"))).isEqualTo(signIn.codeChallenge);
		assertValidClientAssertion(tokenRequest.get("client_assertion"));
	}

	@Test
	void signInGivesANewSessionIdAndRedirectsToTheProfile(CapturedOutput output) {
		SignIn signIn = signIn();

		assertThat(signIn.sessionAfter).isNotEqualTo(signIn.sessionBefore);
		assertThat(signIn.redirect).hasPath(SignInHandlers.AFTER_SIGN_IN);
		assertThat(output).contains("Signed in: user=entra:" + StubEntra.USER_OID + " client=entra");
		// The user's details come from the ID token: UserInfo (Microsoft Graph) isn't called
		assertThat(ENTRA.userInfoCalls()).isZero();
	}

	@Test
	void signInWithAWrongStateIsRefused(CapturedOutput output) {
		client.get().uri("/oauth2/authorization/entra").exchange().expectStatus().isFound();

		client.get().uri("/login/oauth2/code/entra?code=stub-code&state=forged-state").exchange()
				.expectStatus().isUnauthorized()
				.expectBody().jsonPath("$.title").isEqualTo("Sign-in failed");

		assertThat(ENTRA.tokenRequests()).isEmpty(); // the code is never exchanged
		assertThat(output).contains("Sign-in failed: authorization_request_not_found");
	}

	@Test
	void signInWithAWrongNonceIsRefused(CapturedOutput output) {
		ENTRA.forgeNonce = true; // an ID token that wasn't issued for this sign-in (replay)
		SignIn refused = signInExpecting(401);

		assertThat(output).contains("Sign-in failed: invalid_nonce");
		// No session with tokens: the API call goes on without a token (order-service answers 401)
		client.get().uri("/api/v1/me").cookie("SESSION", refused.sessionBefore).exchange().expectStatus().isOk();
		assertThat(ORDER_SERVICE.last().header("Authorization")).isNull();
	}

	// ---------- API calls with the session ----------

	@Test
	void apiCallWithOnlyTheCookieGetsTheSessionsAccessToken(CapturedOutput output) {
		SignIn signIn = signIn();

		client.get().uri("/api/v1/me").cookie("SESSION", signIn.sessionAfter).exchange().expectStatus().isOk();

		assertThat(ORDER_SERVICE.last().header("Authorization")).isEqualTo("Bearer " + signIn.accessToken);
		assertThat(output).contains("GET /api/v1/me -> 200").contains("route=orders user=entra:" + StubEntra.USER_OID);
	}

	@Test
	void expiringAccessTokenIsRefreshedWithAClientAssertion(CapturedOutput output) throws Exception {
		ENTRA.accessTokenSeconds = 30; // within Spring Security's 60-second margin: renewed before the next call
		SignIn signIn = signIn();
		ENTRA.accessTokenSeconds = 3600;

		client.get().uri("/api/v1/me").cookie("SESSION", signIn.sessionAfter).exchange().expectStatus().isOk();

		Map<String, String> refresh = ENTRA.lastTokenRequest();
		assertThat(refresh).containsEntry("grant_type", "refresh_token")
				.containsEntry("refresh_token", signIn.refreshToken).doesNotContainKey("client_secret");
		assertValidClientAssertion(refresh.get("client_assertion"));
		assertThat(ORDER_SERVICE.last().header("Authorization")).isEqualTo("Bearer " + ENTRA.lastAccessToken())
				.isNotEqualTo("Bearer " + signIn.accessToken);
		assertThat(output).contains("Access token refreshed: client=entra");
	}

	@Test
	void failedRefreshAsksTheUserToSignInAgain(CapturedOutput output) {
		ENTRA.accessTokenSeconds = 30;
		SignIn signIn = signIn();
		ENTRA.refuseRefresh = true; // e.g. the refresh token expired or was revoked
		int callsBefore = ORDER_SERVICE.calls();

		client.get().uri("/api/v1/me").cookie("SESSION", signIn.sessionAfter).exchange()
				.expectStatus().isUnauthorized()
				.expectBody().jsonPath("$.title").isEqualTo("Sign-in expired")
				.jsonPath("$.detail").isEqualTo("Your sign-in has expired. Sign in again.");

		assertThat(ORDER_SERVICE.calls()).isEqualTo(callsBefore);
		assertThat(output).contains("Token refresh failed: invalid_grant").doesNotContain("AADSTS700082");
	}

	// ---------- Design decisions D2 and D3: a client's own bearer token wins; CSRF for session requests only ----------

	@Test
	void ownBearerTokenGoesOnUnchangedEvenWithASession() {
		SignIn signIn = signIn();

		client.get().uri("/api/v1/me").cookie("SESSION", signIn.sessionAfter)
				.header("Authorization", "Bearer token-of-the-client").exchange().expectStatus().isOk();

		assertThat(ORDER_SERVICE.last().header("Authorization")).isEqualTo("Bearer token-of-the-client");
	}

	@Test
	void stateChangingCallWithOnlyTheCookieNeedsACsrfToken() {
		SignIn signIn = signIn();
		int callsBefore = ORDER_SERVICE.calls();

		client.post().uri("/api/v1/orders").cookie("SESSION", signIn.sessionAfter).exchange()
				.expectStatus().isForbidden();

		assertThat(ORDER_SERVICE.calls()).isEqualTo(callsBefore); // refused at the gateway
	}

	@Test
	void stateChangingCallWithItsOwnBearerTokenNeedsNoCsrfToken() {
		SignIn signIn = signIn();

		client.post().uri("/api/v1/orders").cookie("SESSION", signIn.sessionAfter)
				.header("Authorization", "Bearer token-of-the-client").exchange().expectStatus().isOk();

		assertThat(ORDER_SERVICE.last().method()).isEqualTo("POST");
		assertThat(ORDER_SERVICE.last().header("Authorization")).isEqualTo("Bearer token-of-the-client");
	}

	@Test
	void apiClientWithoutSessionIsPassedOnAsItIs() {
		client.post().uri("/api/v1/orders").header("Authorization", "Bearer token-of-the-client").exchange()
				.expectStatus().isOk();

		assertThat(ORDER_SERVICE.last().header("Authorization")).isEqualTo("Bearer token-of-the-client");
	}

	// ---------- Logging ----------

	@Test
	void noTokenOrCodeIsLogged(CapturedOutput output) {
		ENTRA.accessTokenSeconds = 30; // also a refresh
		SignIn signIn = signIn();
		client.get().uri("/api/v1/me").cookie("SESSION", signIn.sessionAfter).exchange().expectStatus().isOk();

		assertThat(output).contains("Signed in:").contains("Access token refreshed")
				.doesNotContain(signIn.code).doesNotContain(signIn.accessToken).doesNotContain(signIn.refreshToken)
				.doesNotContain(ENTRA.lastAccessToken()).doesNotContain(signIn.sessionAfter)
				.doesNotContain("client_assertion=").doesNotContain("Penn Example")
				.doesNotContain("penn@example.test");
	}

	// ---------- Helpers: the browser's part ----------

	/** What one sign-in produced. */
	private record SignIn(String sessionBefore, String sessionAfter, String code, String codeChallenge, URI redirect,
			String accessToken, String refreshToken) {
	}

	private SignIn signIn() {
		return signInExpecting(302);
	}

	/** Start at the gateway, "sign in at Entra", come back with a code; {@code status} = the callback's answer. */
	private SignIn signInExpecting(int status) {
		EntityExchangeResult<Void> start = client.get().uri("/oauth2/authorization/entra").exchange()
				.expectStatus().isFound().expectBody().isEmpty();
		String sessionBefore = cookie(start, "SESSION");
		Map<String, String> query = query(start.getResponseHeaders().getLocation());
		ENTRA.nonce = query.get("nonce"); // Entra puts the nonce it received into the ID token
		String code = "stub-code-" + Instant.now().toEpochMilli();

		// Where Entra sends the browser back (the gateway's redirect_uri, on the test's port)
		URI callback = URI.create(query.get("redirect_uri") + "?code=" + code + "&state="
				+ URLEncoder.encode(query.get("state"), StandardCharsets.UTF_8));
		EntityExchangeResult<String> back = client.get().uri(callback).cookie("SESSION", sessionBefore).exchange()
				.expectStatus().isEqualTo(status).expectBody(String.class).returnResult();
		String sessionAfter = status == 302 ? cookie(back, "SESSION") : null;
		return new SignIn(sessionBefore, sessionAfter, code, query.get("code_challenge"),
				back.getResponseHeaders().getLocation(), ENTRA.lastAccessToken(), ENTRA.lastRefreshToken());
	}

	/** The client assertion is signed with the gateway's certificate key and names the certificate. */
	private static void assertValidClientAssertion(String assertion) throws Exception {
		SignedJWT jwt = SignedJWT.parse(assertion);
		assertThat(jwt.verify(new RSASSAVerifier(GATEWAY_CERTIFICATE.publicKey()))).isTrue();
		assertThat(jwt.getHeader().getAlgorithm().getName()).isEqualTo("RS256");
		byte[] der = GATEWAY_CERTIFICATE.certificate().getEncoded();
		Map<String, Object> header = jwt.getHeader().toJSONObject();
		assertThat(header.get("x5t")).isEqualTo(Base64URL.encode(MessageDigest.getInstance("SHA-1").digest(der)).toString());
		assertThat(header.get("x5t#S256"))
				.isEqualTo(Base64URL.encode(MessageDigest.getInstance("SHA-256").digest(der)).toString());
		var claims = jwt.getJWTClaimsSet();
		assertThat(claims.getIssuer()).isEqualTo(StubEntra.CLIENT_ID);
		assertThat(claims.getSubject()).isEqualTo(StubEntra.CLIENT_ID);
		assertThat(claims.getAudience()).containsExactly(ENTRA.tokenEndpoint());
		assertThat(claims.getJWTID()).isNotBlank();
		assertThat(claims.getExpirationTime().getTime() - claims.getIssueTime().getTime()).isLessThanOrEqualTo(60_000);
	}

	private static String s256(String verifier) throws Exception {
		byte[] digest = MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII));
		return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
	}

	private static String cookie(EntityExchangeResult<?> result, String name) {
		ResponseCookie cookie = result.getResponseCookies().getFirst(name);
		assertThat(cookie).as("Set-Cookie " + name).isNotNull();
		return cookie.getValue();
	}

	private static Map<String, String> query(URI uri) {
		Map<String, String> values = new LinkedHashMap<>();
		for (String pair : uri.getRawQuery().split("&")) {
			int eq = pair.indexOf('=');
			values.put(URLDecoder.decode(pair.substring(0, eq), StandardCharsets.UTF_8),
					URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8));
		}
		return values;
	}
}
