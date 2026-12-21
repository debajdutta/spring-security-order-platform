package io.github.debajdutta.inventoryservice.security;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import javax.net.ssl.SSLContext;

import io.github.debajdutta.inventoryservice.support.TestPki;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.bean.override.convention.TestBean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The whole path over a real HTTPS connection, as order-service makes it:
 * <pre>
 *   TLS handshake (client certificate from our CA)  -&gt; workload allow-list  -&gt; token: signature, issuer, expiry,
 *   audience  -&gt; scope rule  -&gt; 200 with the stock
 * </pre>
 * Tokens are <b>really signed</b> (a test RSA key standing in for the auth-server's) and checked by a real
 * {@link NimbusJwtDecoder} with our {@link SecurityConfig#tokenValidator}, so this also proves that the validator is
 * wired into the decoder: the other tests check the pieces separately (ready-made tokens in StockApiTests, the
 * validator alone in TokenValidatorTests). Certificates come from {@link TestPki}.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@ExtendWith(OutputCaptureExtension.class)
class MtlsHandshakeTests {

	/** app.security.issuer-uri's default: the auth-server. */
	private static final String ISSUER = "http://localhost:9000";

	private static final KeyPair SIGNING_KEY = rsaKeyPair();

	private static final TestPki PKI = TestPki.get();

	/** Replaces the decoder that would fetch the auth-server's keys: same validators, the test key instead. */
	@TestBean
	JwtDecoder jwtDecoder;

	static JwtDecoder jwtDecoder() {
		NimbusJwtDecoder decoder = NimbusJwtDecoder.withPublicKey((RSAPublicKey) SIGNING_KEY.getPublic()).build();
		decoder.setJwtValidator(SecurityConfig.tokenValidator(ISSUER, "inventory-service"));
		return decoder;
	}

	@LocalServerPort
	int port;

	@Test
	void orderServiceWithItsCertificateAndTokenGetsTheStock() throws Exception {
		HttpResponse<String> response = get(PKI.orderService(), token("inventory-service", "inventory.read"));

		assertThat(response.statusCode()).isEqualTo(200);
		assertThat(response.body()).contains("\"product\":\"Wireless Mouse\"");
	}

	@Test
	void tokenForAnotherApiIs401EvenOverMutualTls() throws Exception {
		// A real token from the same issuer, but meant for order-service: the audience check must refuse it
		HttpResponse<String> response = get(PKI.orderService(), token("order-service", "inventory.read"));

		assertThat(response.statusCode()).isEqualTo(401);
		assertThat(response.headers().firstValue("WWW-Authenticate")).hasValueSatisfying(
				challenge -> assertThat(challenge).contains("invalid_token"));
	}

	@Test
	void tokenWithoutTheReadScopeIs403() throws Exception {
		assertThat(get(PKI.orderService(), token("inventory-service", "orders.read")).statusCode()).isEqualTo(403);
	}

	@Test
	void noClientCertificateIsRefusedInTheHandshake() {
		assertThatThrownBy(() -> get(null, token("inventory-service", "inventory.read")))
				.isInstanceOf(IOException.class);
	}

	@Test
	void certificateFromAnotherCaIsRefusedInTheHandshake() {
		assertThatThrownBy(() -> get(PKI.foreignClient(), token("inventory-service", "inventory.read")))
				.isInstanceOf(IOException.class);
	}

	@Test
	void ourCaButAWorkloadThatIsNotAllowedIs403(CapturedOutput output) throws Exception {
		HttpResponse<String> response = get(PKI.reportingService(), token("inventory-service", "inventory.read"));

		assertThat(response.statusCode()).isEqualTo(403);
		assertThat(output).contains("Client certificate not allowed: workload=reporting-service");
	}

	@Test
	void accessLogNamesTheWorkloadAndTheClient(CapturedOutput output) throws Exception {
		get(PKI.orderService(), token("inventory-service", "inventory.read"));

		assertThat(output).contains("GET /api/v1/stock -> 200").contains("workload=order-service client=order-service");
	}

	/** GET /api/v1/stock over HTTPS, presenting {@code client} (none if null), trusting only our CA. */
	private HttpResponse<String> get(TestPki.Issued client, String token) throws IOException, InterruptedException {
		SSLContext tls = PKI.clientContext(client, PKI.ca().certificate());
		try (HttpClient http = HttpClient.newBuilder().sslContext(tls).connectTimeout(Duration.ofSeconds(5)).build()) {
			HttpRequest request = HttpRequest.newBuilder(
							URI.create("https://localhost:" + port + "/api/v1/stock?product=Wireless%20Mouse"))
					.header("Authorization", "Bearer " + token)
					.timeout(Duration.ofSeconds(5))
					.build();
			return http.send(request, HttpResponse.BodyHandlers.ofString());
		}
	}

	/** A token as the auth-server issues it to order-service (Client Credentials), signed with the test key. */
	private static String token(String audience, String scope) {
		JwtEncoder encoder = NimbusJwtEncoder.withKeyPair((RSAPublicKey) SIGNING_KEY.getPublic(),
				(RSAPrivateKey) SIGNING_KEY.getPrivate()).build();
		Instant now = Instant.now();
		JwtClaimsSet claims = JwtClaimsSet.builder()
				.issuer(ISSUER).subject("order-service").audience(List.of(audience))
				.claim("client_id", "order-service").claim("scope", scope)
				.issuedAt(now).expiresAt(now.plusSeconds(300))
				.build();
		return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(SignatureAlgorithm.RS256).build(), claims))
				.getTokenValue();
	}

	private static KeyPair rsaKeyPair() {
		try {
			KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
			generator.initialize(2048);
			return generator.generateKeyPair();
		}
		catch (Exception ex) {
			throw new IllegalStateException(ex);
		}
	}
}
