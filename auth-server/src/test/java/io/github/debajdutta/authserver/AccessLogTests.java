package io.github.debajdutta.authserver;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** The auth-server access log: one line per request, only safe parameters, never secrets or codes. */
@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class AccessLogTests {

	@Autowired
	MockMvc mvc;

	@Test
	void tokenRequestIsLoggedWithoutTheSecret(CapturedOutput output) throws Exception {
		mvc.perform(post("/oauth2/token")
				.with(httpBasic("order-batch", "batch-secret"))
				.contentType(MediaType.APPLICATION_FORM_URLENCODED)
				.param("grant_type", "client_credentials")
				.param("scope", "orders.read"));

		assertThat(output).contains("POST /oauth2/token -> 200")
				.contains("grant_type=client_credentials")
				.contains("client=order-batch")
				.doesNotContain("batch-secret");
	}

	@Test
	void authorizeRedirectIsLoggedWithoutTheCode(CapturedOutput output) throws Exception {
		MockHttpSession session = (MockHttpSession) mvc.perform(formLogin().user("paige").password("password"))
				.andReturn().getRequest().getSession(false);
		mvc.perform(get("/oauth2/authorize").session(session)
				.queryParam("response_type", "code")
				.queryParam("client_id", "postman")
				.queryParam("scope", "openid orders.read")
				.queryParam("redirect_uri", "https://oauth.pstmn.io/v1/callback")
				.queryParam("code_challenge", "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM")
				.queryParam("code_challenge_method", "S256"));

		assertThat(output).contains("GET /oauth2/authorize -> 302")
				.contains("client_id=postman")
				.contains("redirect=https://oauth.pstmn.io/v1/callback")
				.doesNotContain("callback?code=")              // the code is in the query string: not logged
				.doesNotContain("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM");
	}

	@Test
	void callerSuppliedValuesCannotForgeLogLines(CapturedOutput output) throws Exception {
		// Log injection attempt: a line break followed by a fake log entry, in a parameter and in the username
		mvc.perform(post("/oauth2/token")
				.with(httpBasic("order-batch", "batch-secret"))
				.contentType(MediaType.APPLICATION_FORM_URLENCODED)
				.param("grant_type", "client_credentials")
				.param("scope", "orders.read\nFORGED-LINE scope"));
		mvc.perform(formLogin().user("mallory\nFORGED-LINE Sign-in succeeded: user=ada").password("x"));

		assertThat(output.getAll().lines()).noneMatch(line -> line.startsWith("FORGED-LINE"));
		assertThat(output).contains("orders.read_FORGED-LINE scope")          // kept on one line, made visible
				.contains("user=mallory_FORGED-LINE");
	}

	@Test
	void signInIsLoggedWithoutThePassword(CapturedOutput output) throws Exception {
		mvc.perform(formLogin().user("paige").password("password-that-must-not-appear"));

		assertThat(output).contains("POST /login -> 302").doesNotContain("password-that-must-not-appear");
	}
}
