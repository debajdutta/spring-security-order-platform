package io.github.debajdutta.gateway.edge;

import java.net.ConnectException;

import io.netty.channel.ConnectTimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.security.oauth2.client.ClientAuthorizationException;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebExceptionHandler;
import reactor.core.publisher.Mono;

/**
 * Every error the gateway itself answers becomes an RFC 9457 Problem Details body with a <b>fixed</b> text, never
 * the exception's message: the default error answers can name internal hosts and ports ("Connection refused:
 * localhost/127.0.0.1:8080") or timeouts, which tell an attacker what sits behind the gateway.
 * <pre>
 *   order-service not reachable (refused, connect timeout)  503 + Retry-After: 30   WARN with the cause type
 *   order-service too slow (response timeout)               504                     WARN
 *   no route for the path                                   404                     (access log only)
 *   refreshing the session's token failed (sign-in mode)    401                     WARN with Entra's error code
 *   other ResponseStatusException                           its status              (access log only)
 *   anything else                                           500                     ERROR with the type only
 * </pre>
 * Answers that order-service sends (its own 401, 403, 409, 503...) pass through unchanged; this handler only sees
 * failures inside the gateway. Every body carries the {@code requestId} ({@link RequestIdFilter}); the bodies are
 * written by {@link ProblemResponse}.
 * <p>
 * Order -2: before Spring Boot's default error handler (-1), which would otherwise write its own JSON.
 */
@Component
@Order(-2)
class UpstreamErrorHandler implements WebExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(UpstreamErrorHandler.class);

	@Override
	public Mono<Void> handle(ServerWebExchange exchange, Throwable ex) {
		ServerHttpResponse response = exchange.getResponse();
		if (response.isCommitted()) {
			return Mono.error(ex);
		}
		String path = exchange.getRequest().getPath().value();
		String requestId = exchange.getAttributeOrDefault(RequestIdFilter.ATTRIBUTE, "-");

		if (ex instanceof ClientAuthorizationException denied) {
			// The session's access token had expired and refreshing it failed (refresh token expired or revoked):
			// the user must sign in again. Only Entra's error code is logged, never its description.
			log.warn("Token refresh failed: {} path={} request={} -> 401",
					LogSafe.value(denied.getError().getErrorCode()), LogSafe.value(path), requestId);
			return ProblemResponse.write(exchange, HttpStatus.UNAUTHORIZED, "Sign-in expired",
					"Your sign-in has expired. Sign in again.");
		}
		if (isConnectFailure(ex)) {
			log.warn("order-service not reachable ({}): path={} request={} -> 503", rootCause(ex).getClass().getSimpleName(),
					LogSafe.value(path), requestId);
			response.getHeaders().set("Retry-After", "30");
			return ProblemResponse.write(exchange, HttpStatus.SERVICE_UNAVAILABLE, "Service unavailable",
					"The order service can't be reached right now. Try again shortly.");
		}
		if (ex instanceof ResponseStatusException status) {
			HttpStatusCode code = status.getStatusCode();
			if (code.value() == HttpStatus.GATEWAY_TIMEOUT.value()) {
				log.warn("order-service didn't answer in time: path={} request={} -> 504", LogSafe.value(path), requestId);
				return ProblemResponse.write(exchange, code, "Gateway timeout",
						"The order service didn't answer in time. Try again shortly.");
			}
			if (code.value() == HttpStatus.NOT_FOUND.value()) {
				return ProblemResponse.write(exchange, code, "Not found", "No API at this path.");
			}
			HttpStatus known = HttpStatus.resolve(code.value());
			return ProblemResponse.write(exchange, code, known == null ? "Error" : known.getReasonPhrase(), null);
		}
		log.error("Unexpected gateway error ({}): path={} request={} -> 500", ex.getClass().getSimpleName(),
				LogSafe.value(path), requestId);
		log.debug("Unexpected gateway error, details", ex);
		return ProblemResponse.write(exchange, HttpStatus.INTERNAL_SERVER_ERROR, "Internal error",
				"Something went wrong in the gateway.");
	}

	private static boolean isConnectFailure(Throwable ex) {
		for (Throwable t = ex; t != null; t = t.getCause()) {
			if (t instanceof ConnectException || t instanceof ConnectTimeoutException) {
				return true;
			}
			if (t.getCause() == t) {
				break;
			}
		}
		return false;
	}

	private static Throwable rootCause(Throwable ex) {
		Throwable root = ex;
		while (root.getCause() != null && root.getCause() != root) {
			root = root.getCause();
		}
		return root;
	}
}
