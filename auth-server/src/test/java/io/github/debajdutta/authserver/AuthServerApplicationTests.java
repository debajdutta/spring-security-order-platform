package io.github.debajdutta.authserver;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The public endpoints every OAuth2 / OIDC client and resource server relies on. */
@SpringBootTest
@AutoConfigureMockMvc
class AuthServerApplicationTests {

	@Autowired
	MockMvc mvc;

	@Test
	void discoveryDocumentAdvertisesIssuerAndEndpoints() throws Exception {
		mvc.perform(get("/.well-known/openid-configuration"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.issuer").value("http://localhost:9000"))
				.andExpect(jsonPath("$.authorization_endpoint").value("http://localhost:9000/oauth2/authorize"))
				.andExpect(jsonPath("$.token_endpoint").value("http://localhost:9000/oauth2/token"))
				.andExpect(jsonPath("$.jwks_uri").value("http://localhost:9000/oauth2/jwks"));
	}

	@Test
	void publicKeysArePublished() throws Exception {
		mvc.perform(get("/oauth2/jwks"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.keys[0].kty").value("RSA"));
	}
}
