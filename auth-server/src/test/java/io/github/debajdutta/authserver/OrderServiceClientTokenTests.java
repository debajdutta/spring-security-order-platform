package io.github.debajdutta.authserver;

import com.jayway.jsonpath.JsonPath;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Phase 7: the {@code order-service} client, used by order-service to call inventory-service as itself (Client
 * Credentials). Its tokens are for inventory-service only ({@code aud}) and only for reading stock (least privilege).
 */
@SpringBootTest
@AutoConfigureMockMvc
class OrderServiceClientTokenTests {

	private static final String CLIENT_ID = "order-service";
	private static final String CLIENT_SECRET = "order-service-secret";

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	@Test
	void tokenIsForInventoryServiceOnly() throws Exception {
		String body = mvc.perform(post("/oauth2/token")
						.with(httpBasic(CLIENT_ID, CLIENT_SECRET))
						.contentType(MediaType.APPLICATION_FORM_URLENCODED)
						.param("grant_type", "client_credentials")
						.param("scope", "inventory.read"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.scope").value("inventory.read"))
				.andReturn().getResponse().getContentAsString();

		JWTClaimsSet claims = SignedJWT.parse(JsonPath.<String>read(body, "$.access_token")).getJWTClaimsSet();
		assertThat(claims.getSubject()).isEqualTo(CLIENT_ID);                        // no user: the service itself
		assertThat(claims.getAudience()).containsExactly("inventory-service");     // useless at order-service
		assertThat(claims.getStringClaim("client_id")).isEqualTo(CLIENT_ID);
		assertThat(claims.getStringListClaim("scope")).containsExactly("inventory.read");
		assertThat(claims.getClaim("roles")).isNull();                               // no application roles needed
	}

	@Test
	void mayNotChangeStock() throws Exception {
		mvc.perform(post("/oauth2/token")
						.with(httpBasic(CLIENT_ID, CLIENT_SECRET))
						.contentType(MediaType.APPLICATION_FORM_URLENCODED)
						.param("grant_type", "client_credentials")
						.param("scope", "inventory.write"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error").value("invalid_scope"));
	}

	@Test
	void mayNotCallTheOrdersApi() throws Exception {
		mvc.perform(post("/oauth2/token")
						.with(httpBasic(CLIENT_ID, CLIENT_SECRET))
						.contentType(MediaType.APPLICATION_FORM_URLENCODED)
						.param("grant_type", "client_credentials")
						.param("scope", "orders.read"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error").value("invalid_scope"));
	}

	@Test
	void secretIsStoredAsAHashOnly() {
		String stored = jdbc.queryForObject(
				"SELECT client_secret FROM oauth2_registered_client WHERE client_id = 'order-service'", String.class);
		assertThat(stored).startsWith("{bcrypt}$2a$").doesNotContain(CLIENT_SECRET);
	}
}
