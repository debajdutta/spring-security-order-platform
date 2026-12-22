package io.github.debajdutta.gateway.bff;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.http.MediaType;
import org.springframework.web.reactive.function.server.RouterFunction;
import org.springframework.web.reactive.function.server.RouterFunctions;
import org.springframework.web.reactive.function.server.ServerResponse;

/**
 * {@code GET /signed-out}: where Entra sends the browser after logout ({@code post_logout_redirect_uri}). A fixed
 * page, so the logout ends somewhere that needs no session; once the browser app goes through the gateway, this
 * becomes the app's own page. Handled by the gateway itself, never routed to order-service.
 */
@Configuration(proxyBeanMethods = false)
@Profile("entra")
class SignedOutPage {

	static final String PATH = "/signed-out";

	private static final String HTML = """
			<!DOCTYPE html>
			<html lang="en"><head><meta charset="utf-8"><title>Signed out</title></head>
			<body><h1>Signed out</h1><p>You are signed out of the order platform and of Microsoft Entra ID.</p>
			<p><a href="/oauth2/authorization/entra">Sign in again</a></p></body></html>
			""";

	@Bean
	RouterFunction<ServerResponse> signedOutRoute() {
		return RouterFunctions.route()
				.GET(PATH, request -> ServerResponse.ok().contentType(MediaType.TEXT_HTML).bodyValue(HTML))
				.build();
	}
}
