package io.github.debajdutta.authserver;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.interfaces.RSAPublicKey;

import com.jayway.jsonpath.JsonPath;
import com.nimbusds.jose.crypto.RSASSAVerifier;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The whole application with a signing keystore configured, as when started with {@code SIGNING_KEYSTORE}:
 * {@code /oauth2/jwks} publishes the keystore's public key (never the private part) under its RFC 7638 thumbprint,
 * and the tokens are signed with that key, so anyone holding the public key can verify them.
 */
@SpringBootTest
@AutoConfigureMockMvc
class SigningKeyFromKeystoreTests {

	private static final String PASSWORD = "test-store-password";
	private static final Path KEYSTORE = TestKeystores.create(tempDir(), "signing-key.p12", PASSWORD);

	@DynamicPropertySource
	static void signingKeystore(DynamicPropertyRegistry registry) {
		registry.add("app.security.signing-key.location", KEYSTORE::toString);
		registry.add("app.security.signing-key.password", () -> PASSWORD);
	}

	@Autowired
	MockMvc mvc;

	@Test
	void jwksPublishesThePublicKeyFromTheKeystore() throws Exception {
		RSAPublicKey publicKey = TestKeystores.publicKey(KEYSTORE, PASSWORD);
		String thumbprint = new RSAKey.Builder(publicKey).build().computeThumbprint().toString();

		mvc.perform(get("/oauth2/jwks"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.keys.length()").value(1))
				.andExpect(jsonPath("$.keys[0].kid").value(thumbprint))
				.andExpect(jsonPath("$.keys[0].use").value("sig"))
				.andExpect(jsonPath("$.keys[0].alg").value("RS256"))
				.andExpect(jsonPath("$.keys[0].n").value(new RSAKey.Builder(publicKey).build().getModulus().toString()))
				.andExpect(jsonPath("$.keys[0].d").doesNotExist());   // the private exponent stays private
	}

	@Test
	void tokensAreSignedWithTheKeystoreKey() throws Exception {
		RSAPublicKey publicKey = TestKeystores.publicKey(KEYSTORE, PASSWORD);
		String body = mvc.perform(post("/oauth2/token")
						.with(httpBasic("order-batch", "batch-secret"))
						.contentType(MediaType.APPLICATION_FORM_URLENCODED)
						.param("grant_type", "client_credentials")
						.param("scope", "orders.read"))
				.andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();

		SignedJWT jwt = SignedJWT.parse(JsonPath.<String>read(body, "$.access_token"));
		assertThat(jwt.getHeader().getKeyID())
				.isEqualTo(new RSAKey.Builder(publicKey).build().computeThumbprint().toString());
		assertThat(jwt.verify(new RSASSAVerifier(publicKey))).as("signature verifies with the public key").isTrue();
	}

	private static Path tempDir() {
		try {
			return Files.createTempDirectory("auth-server-signing-key");
		}
		catch (IOException ex) {
			throw new IllegalStateException(ex);
		}
	}
}
