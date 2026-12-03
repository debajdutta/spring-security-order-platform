package io.github.debajdutta.authserver;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.authenticated;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.unauthenticated;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Users sign in at the authorization server (form login, demo password {@code password}),
 * and the first half of the Authorization Code flow: sign-in, then a code for the client.
 */
@SpringBootTest
@AutoConfigureMockMvc
class UserSignInTests {

	@Autowired
	MockMvc mvc;

	@Test
	void userSignsInWithCorrectPassword() throws Exception {
		mvc.perform(formLogin().user("paige").password("password"))
				.andExpect(authenticated().withUsername("paige").withRoles("READER"));
	}

	@Test
	void userWithoutRolesCanStillSignIn() throws Exception {
		// Signing in proves who you are; what noah may do is decided later, by the API.
		mvc.perform(formLogin().user("noah").password("password"))
				.andExpect(authenticated().withUsername("noah"));
	}

	@Test
	void wrongPasswordIsRejected() throws Exception {
		mvc.perform(formLogin().user("paige").password("wrong"))
				.andExpect(unauthenticated())
				.andExpect(redirectedUrl("/login?error"));
	}

	@Test
	void unknownUserIsRejected() throws Exception {
		mvc.perform(formLogin().user("mallory").password("password"))
				.andExpect(unauthenticated())
				.andExpect(redirectedUrl("/login?error"));
	}

	@Test
	void authorizeRequestFromBrowserWithoutSignInGoesToLoginPage() throws Exception {
		mvc.perform(authorizeRequest().accept(MediaType.TEXT_HTML))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/login"));
	}

	@Test
	void signedInUserGetsAnAuthorizationCodeForPostman() throws Exception {
		String location = mvc.perform(authorizeRequest().with(user("paige").roles("READER")))
				.andExpect(status().is3xxRedirection())
				.andReturn().getResponse().getRedirectedUrl();

		// Step 4 of the flow: the browser is sent back to Postman with a one-time code,
		// which Postman exchanges (with the PKCE verifier) for tokens.
		assertThat(location).startsWith("https://oauth.pstmn.io/v1/callback?code=");
	}

	/**
	 * GET /oauth2/authorize as Postman sends it. The PKCE challenge is the example pair from
	 * RFC 7636 (verifier {@code dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk}).
	 */
	private static MockHttpServletRequestBuilder authorizeRequest() {
		return get("/oauth2/authorize")
				.queryParam("response_type", "code")
				.queryParam("client_id", "postman")
				.queryParam("scope", "openid orders.read")
				.queryParam("redirect_uri", "https://oauth.pstmn.io/v1/callback")
				.queryParam("code_challenge", "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM")
				.queryParam("code_challenge_method", "S256");
	}
}
