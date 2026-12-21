package io.github.debajdutta.authserver;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.List;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.oauth2.core.endpoint.OAuth2ParameterNames;
import org.springframework.security.oauth2.server.authorization.JdbcOAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.OAuth2Authorization;
import org.springframework.security.oauth2.server.authorization.OAuth2TokenType;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.util.UriComponentsBuilder;

import io.github.debajdutta.authserver.security.DemoClientSeeder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Clients and authorizations in the auth-server's own database (Spring Security's standard {@code oauth2_*} tables;
 * H2 in tests, MySQL {@code auth_db} when running): clients are seeded once with hashed secrets, and every grant is
 * stored, so a code issued before a restart (or by another instance) can still be found.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class ClientsDatabaseTests {

	private static final String REDIRECT_URI = "https://oauth.pstmn.io/v1/callback";
	// Example pair from RFC 7636: challenge = BASE64URL(SHA-256(verifier))
	private static final String VERIFIER = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk";
	private static final String CHALLENGE = "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM";

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	DemoClientSeeder seeder;

	@Autowired
	RegisteredClientRepository clients;

	@Test
	void demoClientsAreInTheDatabase() {
		List<String> ids = jdbc.queryForList(
				"SELECT client_id FROM oauth2_registered_client ORDER BY client_id", String.class);
		assertThat(ids).containsExactly("order-batch", "order-service", "postman");
		assertThat(clients.findByClientId("postman").getClientSettings().isRequireProofKey()).isTrue();
		assertThat(clients.findByClientId("order-batch").getScopes()).containsExactly("orders.read");
	}

	@Test
	void clientSecretIsStoredAsAHashOnly() {
		String stored = jdbc.queryForObject(
				"SELECT client_secret FROM oauth2_registered_client WHERE client_id = 'order-batch'", String.class);
		assertThat(stored).startsWith("{bcrypt}$2a$").doesNotContain("batch-secret");
		assertThat(jdbc.queryForObject(
				"SELECT client_secret FROM oauth2_registered_client WHERE client_id = 'postman'", String.class))
				.isNull();   // public client: no secret at all
	}

	@Test
	void seedingAgainCreatesNothing(CapturedOutput output) {
		assertThat(seeder.seed()).isZero();
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM oauth2_registered_client", Integer.class)).isEqualTo(3);
		assertThat(output).contains("Clients: 3 in database (created 0)").doesNotContain("{bcrypt}");
	}

	@Test
	void unknownClientIsRejected() throws Exception {
		mvc.perform(clientCredentials("nobody", "whatever"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.error").value("invalid_client"));
	}

	@Test
	void wrongSecretIsRejected() throws Exception {
		mvc.perform(clientCredentials("order-batch", "wrong-secret"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.error").value("invalid_client"));
	}

	@Test
	void issuedTokenIsStoredAsAnAuthorization() throws Exception {
		int before = authorizationsOf("order-batch");

		mvc.perform(clientCredentials("order-batch", "batch-secret")).andExpect(status().isOk());

		assertThat(authorizationsOf("order-batch")).isEqualTo(before + 1);
	}

	@Test
	void authorizationCodeIsFoundByANewServiceInstance() throws Exception {
		String code = authorizationCodeFor("paige");

		// A new service over the same tables: what the server sees after a restart, or another instance sees
		OAuth2Authorization stored = new JdbcOAuth2AuthorizationService(jdbc, clients)
				.findByToken(code, new OAuth2TokenType(OAuth2ParameterNames.CODE));
		assertThat(stored).isNotNull();
		assertThat(stored.getPrincipalName()).isEqualTo("paige");
		assertThat(stored.getAuthorizedScopes()).containsExactlyInAnyOrder("openid", "orders.read");

		// ... and the code can still be redeemed
		String body = mvc.perform(post("/oauth2/token")
						.contentType(MediaType.APPLICATION_FORM_URLENCODED)
						.param("grant_type", "authorization_code")
						.param("code", code)
						.param("redirect_uri", REDIRECT_URI)
						.param("client_id", "postman")
						.param("code_verifier", VERIFIER))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.access_token").isString())
				.andReturn().getResponse().getContentAsString();

		// The issued token is stored too, with its claims, and can be read back (as /userinfo does)
		OAuth2Authorization withToken = new JdbcOAuth2AuthorizationService(jdbc, clients)
				.findByToken(JsonPath.read(body, "$.access_token"), OAuth2TokenType.ACCESS_TOKEN);
		assertThat(withToken).isNotNull();
		assertThat(withToken.getAccessToken().getClaims())
				.containsEntry("sub", "paige")
				.containsEntry("aud", List.of("order-service"))
				.containsEntry("roles", List.of("READER"));
	}

	private int authorizationsOf(String clientId) {
		return jdbc.queryForObject("""
				SELECT COUNT(*) FROM oauth2_authorization a
				JOIN oauth2_registered_client c ON c.id = a.registered_client_id
				WHERE c.client_id = ?""", Integer.class, clientId);
	}

	private static MockHttpServletRequestBuilder clientCredentials(String clientId, String secret) {
		return post("/oauth2/token")
				.with(httpBasic(clientId, secret))
				.contentType(MediaType.APPLICATION_FORM_URLENCODED)
				.param("grant_type", "client_credentials")
				.param("scope", "orders.read");
	}

	/** Signs in through the login form, then asks for a code as Postman does; returns the code. */
	private String authorizationCodeFor(String username) throws Exception {
		MockHttpSession session = (MockHttpSession) mvc.perform(formLogin().user(username).password("password"))
				.andReturn().getRequest().getSession(false);
		assertThat(session).as("login session").isNotNull();

		String location = mvc.perform(get("/oauth2/authorize")
						.session(session)
						.queryParam("response_type", "code")
						.queryParam("client_id", "postman")
						.queryParam("scope", "openid orders.read")
						.queryParam("redirect_uri", REDIRECT_URI)
						.queryParam("code_challenge", CHALLENGE)
						.queryParam("code_challenge_method", "S256"))
				.andExpect(status().is3xxRedirection())
				.andReturn().getResponse().getRedirectedUrl();
		assertThat(location).startsWith(REDIRECT_URI);
		String raw = UriComponentsBuilder.fromUriString(location).build().getQueryParams().getFirst("code");
		return URLDecoder.decode(raw, StandardCharsets.UTF_8);
	}
}
