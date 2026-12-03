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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The whole Authorization Code flow with PKCE, as Postman runs it:
 * authorize (front channel, user signed in) → code on the callback → token request with the
 * PKCE verifier (back channel) → tokens → call an endpoint with the access token.
 */
@SpringBootTest
@AutoConfigureMockMvc
class AuthorizationCodeFlowTests {

	private static final String REDIRECT_URI = "https://oauth.pstmn.io/v1/callback";
	// Example pair from RFC 7636: challenge = BASE64URL(SHA-256(verifier))
	private static final String VERIFIER = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk";
	private static final String CHALLENGE = "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM";

	@Autowired
	MockMvc mvc;

	@Test
	void codeIsExchangedForTokensAndStateIsEchoedBack() throws Exception {
		String callback = authorizeAs("paige", "xyz-123");
		// The server returns state unchanged; checking it is the client's job.
		assertThat(param(callback, "state")).isEqualTo("xyz-123");

		String body = mvc.perform(tokenRequest(param(callback, "code"), VERIFIER))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.access_token").isString())
				.andExpect(jsonPath("$.id_token").isString())            // because of the openid scope
				.andExpect(jsonPath("$.token_type").value("Bearer"))
				.andExpect(jsonPath("$.scope").value("openid orders.read"))
				// Spring Authorization Server issues no refresh token to a public client
				// (client authentication "none"): it couldn't prove who is redeeming it later.
				.andExpect(jsonPath("$.refresh_token").doesNotExist())
				.andReturn().getResponse().getContentAsString();

		JWTClaimsSet access = SignedJWT.parse(JsonPath.<String>read(body, "$.access_token")).getJWTClaimsSet();
		assertThat(access.getSubject()).isEqualTo("paige");                 // the user, not the client
		assertThat(access.getAudience()).containsExactly("order-service");  // the API it is for
		assertThat(access.getStringClaim("client_id")).isEqualTo("postman");  // the app that asked
		assertThat(access.getStringListClaim("scope")).containsExactlyInAnyOrder("openid", "orders.read");

		JWTClaimsSet id = SignedJWT.parse(JsonPath.<String>read(body, "$.id_token")).getJWTClaimsSet();
		assertThat(id.getSubject()).isEqualTo("paige");
		assertThat(id.getAudience()).containsExactly("postman");           // ID token: for the client
	}

	@Test
	void accessTokenWorksAtTheUserInfoEndpoint() throws Exception {
		String body = mvc.perform(tokenRequest(param(authorizeAs("penn", null), "code"), VERIFIER))
				.andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();
		String accessToken = JsonPath.read(body, "$.access_token");

		mvc.perform(get("/userinfo").header("Authorization", "Bearer " + accessToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.sub").value("penn"));
	}

	@Test
	void wrongVerifierIsRejected() throws Exception {
		// What an attacker who stole the code (but not the verifier) would get.
		mvc.perform(tokenRequest(param(authorizeAs("paige", null), "code"),
						"wrong-verifier-wrong-verifier-wrong-verifier-00"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error").value("invalid_grant"));
	}

	@Test
	void codeCanBeUsedOnlyOnce() throws Exception {
		String code = param(authorizeAs("paige", null), "code");
		mvc.perform(tokenRequest(code, VERIFIER)).andExpect(status().isOk());
		mvc.perform(tokenRequest(code, VERIFIER))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error").value("invalid_grant"));
	}

	@Test
	void userInfoWithoutTokenIsUnauthorized() throws Exception {
		mvc.perform(get("/userinfo")).andExpect(status().isUnauthorized());
	}

	/**
	 * Front channel: sign in through the real login form (as the browser does), then
	 * GET /oauth2/authorize in that session; returns the callback URL.
	 * <p>
	 * A real sign-in matters: Spring Security records how and when the user authenticated
	 * (a password factor with a timestamp), which becomes the ID token's {@code auth_time}.
	 * A mock user from {@code user(...)} has no such timestamp, and the ID token can't be built.
	 */
	private String authorizeAs(String username, String state) throws Exception {
		MockHttpSession session = (MockHttpSession) mvc.perform(formLogin().user(username).password("password"))
				.andReturn().getRequest().getSession(false);
		assertThat(session).as("login session").isNotNull();

		MockHttpServletRequestBuilder request = get("/oauth2/authorize")
				.session(session)
				.queryParam("response_type", "code")
				.queryParam("client_id", "postman")
				.queryParam("scope", "openid orders.read")
				.queryParam("redirect_uri", REDIRECT_URI)
				.queryParam("code_challenge", CHALLENGE)
				.queryParam("code_challenge_method", "S256");
		if (state != null) {
			request.queryParam("state", state);
		}
		String location = mvc.perform(request)
				.andExpect(status().is3xxRedirection())
				.andReturn().getResponse().getRedirectedUrl();
		assertThat(location).startsWith(REDIRECT_URI);
		return location;
	}

	/** Back channel: POST /oauth2/token, form-encoded, public client (client_id only, no secret). */
	private static MockHttpServletRequestBuilder tokenRequest(String code, String verifier) {
		return post("/oauth2/token")
				.contentType(MediaType.APPLICATION_FORM_URLENCODED)
				.param("grant_type", "authorization_code")
				.param("code", code)
				.param("redirect_uri", REDIRECT_URI)
				.param("client_id", "postman")
				.param("code_verifier", verifier);
	}

	private static String param(String url, String name) {
		String raw = UriComponentsBuilder.fromUriString(url).build().getQueryParams().getFirst(name);
		return raw == null ? null : URLDecoder.decode(raw, StandardCharsets.UTF_8);
	}
}
