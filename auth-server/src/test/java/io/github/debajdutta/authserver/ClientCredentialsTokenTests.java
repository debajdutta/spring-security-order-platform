package io.github.debajdutta.authserver;

import com.jayway.jsonpath.JsonPath;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The Client Credentials flow: the {@code order-batch} client authenticates with its own id and
 * secret (HTTP Basic) at the token endpoint and receives a signed JWT that represents the client.
 */
@SpringBootTest
@AutoConfigureMockMvc
class ClientCredentialsTokenTests {

	private static final String CLIENT_ID = "order-batch";
	private static final String CLIENT_SECRET = "batch-secret";

	@Autowired
	MockMvc mvc;

	@Test
	void issuesSignedJwtForTheClient() throws Exception {
		String body = mvc.perform(post("/oauth2/token")
						.with(httpBasic(CLIENT_ID, CLIENT_SECRET))
						.contentType(MediaType.APPLICATION_FORM_URLENCODED)
						.param("grant_type", "client_credentials")
						.param("scope", "orders.read"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.token_type").value("Bearer"))
				.andExpect(jsonPath("$.scope").value("orders.read"))
				.andExpect(jsonPath("$.expires_in").isNumber())
				.andReturn().getResponse().getContentAsString();

		// The access token is a JWT: header.payload.signature. Read its claims (no signature check here;
		// that is the resource server's job, using the keys from /oauth2/jwks).
		String accessToken = JsonPath.read(body, "$.access_token");
		SignedJWT jwt = SignedJWT.parse(accessToken);
		JWTClaimsSet claims = jwt.getJWTClaimsSet();

		assertThat(jwt.getHeader().getAlgorithm().getName()).isEqualTo("RS256");
		assertThat(jwt.getHeader().getKeyID()).isNotBlank();                 // which key signed it
		assertThat(claims.getIssuer()).isEqualTo("http://localhost:9000");
		assertThat(claims.getSubject()).isEqualTo(CLIENT_ID);                 // no user: the client itself
		assertThat(claims.getAudience()).containsExactly("order-service");  // the API it is for
		assertThat(claims.getStringClaim("client_id")).isEqualTo(CLIENT_ID);
		assertThat(claims.getStringListClaim("scope")).containsExactly("orders.read");
		assertThat(claims.getExpirationTime()).isInTheFuture();
	}

	@Test
	void wrongSecretIsRejected() throws Exception {
		mvc.perform(post("/oauth2/token")
						.with(httpBasic(CLIENT_ID, "wrong-secret"))
						.contentType(MediaType.APPLICATION_FORM_URLENCODED)
						.param("grant_type", "client_credentials"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.error").value("invalid_client"));
	}

	@Test
	void scopeNotRegisteredForTheClientIsRejected() throws Exception {
		mvc.perform(post("/oauth2/token")
						.with(httpBasic(CLIENT_ID, CLIENT_SECRET))
						.contentType(MediaType.APPLICATION_FORM_URLENCODED)
						.param("grant_type", "client_credentials")
						.param("scope", "orders.write"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error").value("invalid_scope"));
	}
}
