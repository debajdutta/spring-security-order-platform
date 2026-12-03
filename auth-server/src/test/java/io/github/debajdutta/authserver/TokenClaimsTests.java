package io.github.debajdutta.authserver;

import com.jayway.jsonpath.JsonPath;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Claims added to access tokens (TokenClaimsConfig):
 * <ul>
 *   <li>{@code roles}: the signed-in user's roles, or for Client Credentials the client's application roles;</li>
 *   <li>{@code aud}: the API the token is for ({@code order-service} for orders scopes), and
 *       {@code client_id}: the app that asked.</li>
 * </ul>
 * ID tokens keep their defaults.
 */
@SpringBootTest
@AutoConfigureMockMvc
class TokenClaimsTests {

	private static final String REDIRECT_URI = "https://oauth.pstmn.io/v1/callback";
	private static final String VERIFIER = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk";
	private static final String CHALLENGE = "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM";

	@Autowired
	MockMvc mvc;

	@Test
	void accessTokenCarriesTheAssignedRoleOnly() throws Exception {
		// Only the assigned role, no FACTOR_* authorities, no roles implied by a hierarchy.
		assertThat(accessToken("paige").getStringListClaim("roles")).containsExactly("READER");
		assertThat(accessToken("penn").getStringListClaim("roles")).containsExactly("WRITER");
		assertThat(accessToken("ada").getStringListClaim("roles")).containsExactly("ADMIN");
	}

	@Test
	void userWithoutRolesGetsNoRolesClaim() throws Exception {
		assertThat(accessToken("noah").getClaim("roles")).isNull();
	}

	@Test
	void idTokenHasNoRoles() throws Exception {
		JWTClaimsSet id = SignedJWT.parse(JsonPath.<String>read(userTokens("paige"), "$.id_token")).getJWTClaimsSet();
		assertThat(id.getClaim("roles")).isNull();
	}

	@Test
	void clientCredentialsTokenCarriesTheApplicationRoles() throws Exception {
		// No user: the client's own roles (app.security.client-roles.order-batch=READER)
		String body = mvc.perform(post("/oauth2/token")
						.with(httpBasic("order-batch", "batch-secret"))
						.contentType(MediaType.APPLICATION_FORM_URLENCODED)
						.param("grant_type", "client_credentials")
						.param("scope", "orders.read"))
				.andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();
		JWTClaimsSet access = SignedJWT.parse(JsonPath.<String>read(body, "$.access_token")).getJWTClaimsSet();
		assertThat(access.getSubject()).isEqualTo("order-batch");
		assertThat(access.getStringListClaim("roles")).containsExactly("READER");
	}

	@Test
	void clientRolesDontLeakIntoUserTokensOfOtherClients() throws Exception {
		// The postman client has no application roles; a user's token through it carries the user's role only
		assertThat(accessToken("noah").getClaim("roles")).isNull();
	}

	// ---------- aud: the API the token is for; client_id: the app that asked ----------

	@Test
	void userAccessTokenIsForOrderServiceAndNamesTheClient() throws Exception {
		JWTClaimsSet access = accessToken("paige");
		assertThat(access.getAudience()).containsExactly("order-service");   // not the client any more
		assertThat(access.getStringClaim("client_id")).isEqualTo("postman");
	}

	@Test
	void clientCredentialsTokenIsForOrderServiceToo() throws Exception {
		JWTClaimsSet access = clientCredentialsToken();
		assertThat(access.getAudience()).containsExactly("order-service");
		assertThat(access.getStringClaim("client_id")).isEqualTo("order-batch");
	}

	@Test
	void idTokenAudienceStaysTheClient() throws Exception {
		// The ID token is for the client (OIDC), not for an API
		JWTClaimsSet id = SignedJWT.parse(JsonPath.<String>read(userTokens("paige"), "$.id_token")).getJWTClaimsSet();
		assertThat(id.getAudience()).containsExactly("postman");
	}

	@Test
	void tokenWithoutApiScopesKeepsTheDefaultAudience() throws Exception {
		// Only openid: no API owns it, so the token is only good for this server's /userinfo
		String body = userTokens("paige", "openid");
		JWTClaimsSet access = SignedJWT.parse(JsonPath.<String>read(body, "$.access_token")).getJWTClaimsSet();
		assertThat(access.getAudience()).containsExactly("postman");
		assertThat(access.getStringClaim("client_id")).isEqualTo("postman");
	}

	private JWTClaimsSet accessToken(String username) throws Exception {
		return SignedJWT.parse(JsonPath.<String>read(userTokens(username), "$.access_token")).getJWTClaimsSet();
	}

	private JWTClaimsSet clientCredentialsToken() throws Exception {
		String body = mvc.perform(post("/oauth2/token")
						.with(httpBasic("order-batch", "batch-secret"))
						.contentType(MediaType.APPLICATION_FORM_URLENCODED)
						.param("grant_type", "client_credentials")
						.param("scope", "orders.read"))
				.andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();
		return SignedJWT.parse(JsonPath.<String>read(body, "$.access_token")).getJWTClaimsSet();
	}

	private String userTokens(String username) throws Exception {
		return userTokens(username, "openid orders.read");
	}

	/** Real sign-in, authorize as postman, exchange the code with the PKCE verifier; returns the token response. */
	private String userTokens(String username, String scope) throws Exception {
		MockHttpSession session = (MockHttpSession) mvc.perform(formLogin().user(username).password("password"))
				.andReturn().getRequest().getSession(false);
		String location = mvc.perform(get("/oauth2/authorize").session(session)
						.queryParam("response_type", "code")
						.queryParam("client_id", "postman")
						.queryParam("scope", scope)
						.queryParam("redirect_uri", REDIRECT_URI)
						.queryParam("code_challenge", CHALLENGE)
						.queryParam("code_challenge_method", "S256"))
				.andExpect(status().is3xxRedirection())
				.andReturn().getResponse().getRedirectedUrl();
		String code = URLDecoder.decode(
				UriComponentsBuilder.fromUriString(location).build().getQueryParams().getFirst("code"),
				StandardCharsets.UTF_8);
		return mvc.perform(post("/oauth2/token")
						.contentType(MediaType.APPLICATION_FORM_URLENCODED)
						.param("grant_type", "authorization_code")
						.param("code", code)
						.param("redirect_uri", REDIRECT_URI)
						.param("client_id", "postman")
						.param("code_verifier", VERIFIER))
				.andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();
	}
}
