package io.github.debajdutta.gateway.bff;

import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.http.ResponseCookie;
import org.springframework.test.web.reactive.server.EntityExchangeResult;
import org.springframework.test.web.reactive.server.WebTestClient;

import static org.assertj.core.api.Assertions.assertThat;

/** The browser's part of a sign-in at the gateway, against {@link StubEntra}. */
final class TestBrowser {

	private TestBrowser() {
	}

	/** Signs in; returns the {@code SESSION} cookie value the browser holds afterwards. */
	static String signIn(WebTestClient client, StubEntra entra) {
		EntityExchangeResult<Void> start = client.get().uri("/oauth2/authorization/entra").exchange()
				.expectStatus().isFound().expectBody().isEmpty();
		String session = cookie(start, "SESSION").getValue();
		Map<String, String> query = query(start.getResponseHeaders().getLocation());
		entra.nonce = query.get("nonce");
		URI callback = URI.create(query.get("redirect_uri") + "?code=stub-code-" + Instant.now().toEpochMilli()
				+ "&state=" + URLEncoder.encode(query.get("state"), StandardCharsets.UTF_8));
		EntityExchangeResult<String> back = client.get().uri(callback).cookie("SESSION", session).exchange()
				.expectStatus().isFound().expectBody(String.class).returnResult();
		return cookie(back, "SESSION").getValue();
	}

	static ResponseCookie cookie(EntityExchangeResult<?> result, String name) {
		ResponseCookie cookie = result.getResponseCookies().getFirst(name);
		assertThat(cookie).as("Set-Cookie " + name).isNotNull();
		return cookie;
	}

	static Map<String, String> query(URI uri) {
		Map<String, String> values = new LinkedHashMap<>();
		for (String pair : uri.getRawQuery().split("&")) {
			int eq = pair.indexOf('=');
			values.put(URLDecoder.decode(pair.substring(0, eq), StandardCharsets.UTF_8),
					URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8));
		}
		return values;
	}
}
