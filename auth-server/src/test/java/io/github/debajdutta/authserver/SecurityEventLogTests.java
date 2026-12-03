package io.github.debajdutta.authserver;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** Security events are logged (SecurityEventLog): sign-ins, failures, issued tokens; never secrets. */
@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class SecurityEventLogTests {

	@Autowired
	MockMvc mvc;

	@Test
	void successfulSignInIsLogged(CapturedOutput output) throws Exception {
		mvc.perform(formLogin().user("paige").password("password"));

		assertThat(output).contains("Sign-in succeeded: user=paige");
	}

	@Test
	void failedSignInIsLoggedAsWarningWithoutThePassword(CapturedOutput output) throws Exception {
		mvc.perform(formLogin().user("paige").password("wrong-guess"));

		assertThat(output).contains("WARN").contains("Sign-in failed: user=paige reason=Bad credentials")
				.doesNotContain("wrong-guess");
	}

	@Test
	void issuedAccessTokenIsLoggedWithItsRights(CapturedOutput output) throws Exception {
		String body = mvc.perform(post("/oauth2/token")
						.with(httpBasic("order-batch", "batch-secret"))
						.contentType(MediaType.APPLICATION_FORM_URLENCODED)
						.param("grant_type", "client_credentials")
						.param("scope", "orders.read"))
				.andReturn().getResponse().getContentAsString();

		assertThat(output).contains("Access token issued: sub=order-batch client=order-batch grant=client_credentials "
				+ "aud=[order-service] scopes=[orders.read] roles=[READER]");
		String accessToken = com.jayway.jsonpath.JsonPath.read(body, "$.access_token");
		assertThat(output).doesNotContain(accessToken);   // the token itself is never logged
	}
}
