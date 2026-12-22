package io.github.debajdutta.gateway.bff;

import io.github.debajdutta.gateway.edge.LogSafe;
import io.github.debajdutta.gateway.edge.ProblemResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.web.server.WebFilterExchange;
import org.springframework.security.web.server.authentication.RedirectServerAuthenticationSuccessHandler;
import org.springframework.security.web.server.authentication.ServerAuthenticationFailureHandler;
import org.springframework.security.web.server.authentication.ServerAuthenticationSuccessHandler;
import org.springframework.security.web.server.authentication.logout.ServerLogoutHandler;
import org.springframework.web.server.WebSession;
import reactor.core.publisher.Mono;

/**
 * What happens after Entra sends the browser back, and at logout. Logged: who signed in or out (the user's object
 * ID, an identifier, no name or e-mail) or the OAuth error code; never the code, the tokens or the ID token's other
 * claims.
 */
final class SignInHandlers {

	private static final Logger log = LoggerFactory.getLogger(SignInHandlers.class);

	/** Where the browser goes after signing in: until the Angular app moves to the gateway, the caller's profile. */
	static final String AFTER_SIGN_IN = "/api/v1/me";

	private SignInHandlers() {
	}

	/** New session ID (against session fixation), log line, redirect. */
	static final class Success implements ServerAuthenticationSuccessHandler {

		private final RedirectServerAuthenticationSuccessHandler redirect =
				new RedirectServerAuthenticationSuccessHandler(AFTER_SIGN_IN);

		@Override
		public Mono<Void> onAuthenticationSuccess(WebFilterExchange exchange, Authentication authentication) {
			String client = authentication instanceof OAuth2AuthenticationToken token
					? token.getAuthorizedClientRegistrationId() : "-";
			log.info("Signed in: user={}:{} client={}", client, LogSafe.value(authentication.getName()), client);
			return exchange.getExchange().getSession()
					.flatMap(WebSession::changeSessionId)
					.then(redirect.onAuthenticationSuccess(exchange, authentication));
		}
	}

	/** One line per logout, before the session is gone. */
	static final class SignedOut implements ServerLogoutHandler {

		@Override
		public Mono<Void> logout(WebFilterExchange exchange, Authentication authentication) {
			if (authentication instanceof OAuth2AuthenticationToken token) {
				log.info("Signed out: user={}:{}", token.getAuthorizedClientRegistrationId(),
						LogSafe.value(token.getName()));
			}
			return Mono.empty();
		}
	}

	/**
	 * Wrong or reused {@code state}, wrong {@code nonce}, an invalid ID token, a refused code exchange, or the user
	 * cancelling at Entra: 401 with a fixed text, WARN with the error code.
	 */
	static final class Failure implements ServerAuthenticationFailureHandler {

		@Override
		public Mono<Void> onAuthenticationFailure(WebFilterExchange exchange, AuthenticationException exception) {
			String code = exception instanceof OAuth2AuthenticationException oauth
					? oauth.getError().getErrorCode() : exception.getClass().getSimpleName();
			log.warn("Sign-in failed: {}", LogSafe.value(code));
			return ProblemResponse.write(exchange.getExchange(), HttpStatus.UNAUTHORIZED, "Sign-in failed",
					"Sign-in didn't complete. Start again at /oauth2/authorization/entra.");
		}
	}
}
