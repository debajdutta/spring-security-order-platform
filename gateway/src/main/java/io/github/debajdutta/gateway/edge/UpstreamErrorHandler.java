package io.github.debajdutta.gateway.edge;

import java.net.ConnectException;
import java.nio.charset.StandardCharsets;

import io.netty.channel.ConnectTimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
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
 *   other ResponseStatusException                           its status              (access log only)
 *   anything else                                           500                     ERROR with the type only
 * </pre>
 * Answers that order-service sends (its own 401, 403, 409, 503...) pass through unchanged; this handler only sees
 * failures inside the gateway. Every body carries the {@code requestId} ({@link RequestIdFilter}).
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

		if (isConnectFailure(ex)) {
			log.warn("order-service not reachable ({}): path={} request={} -> 503", rootCause(ex).getClass().getSimpleName(),
					LogSafe.value(path), requestId);
			response.getHeaders().set("Retry-After", "30");
			return write(response, HttpStatus.SERVICE_UNAVAILABLE, "Service unavailable",
					"The order service can't be reached right now. Try again shortly.", path, requestId);
		}
		if (ex instanceof ResponseStatusException status) {
			HttpStatusCode code = status.getStatusCode();
			if (code.value() == HttpStatus.GATEWAY_TIMEOUT.value()) {
				log.warn("order-service didn't answer in time: path={} request={} -> 504", LogSafe.value(path), requestId);
				return write(response, code, "Gateway timeout",
						"The order service didn't answer in time. Try again shortly.", path, requestId);
			}
			if (code.value() == HttpStatus.NOT_FOUND.value()) {
				return write(response, code, "Not found", "No API at this path.", path, requestId);
			}
			HttpStatus known = HttpStatus.resolve(code.value());
			return write(response, code, known == null ? "Error" : known.getReasonPhrase(), null, path, requestId);
		}
		log.error("Unexpected gateway error ({}): path={} request={} -> 500", ex.getClass().getSimpleName(),
				LogSafe.value(path), requestId);
		log.debug("Unexpected gateway error, details", ex);
		return write(response, HttpStatus.INTERNAL_SERVER_ERROR, "Internal error",
				"Something went wrong in the gateway.", path, requestId);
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

	private static Mono<Void> write(ServerHttpResponse response, HttpStatusCode status, String title, String detail,
			String path, String requestId) {
		StringBuilder json = new StringBuilder(160)
				.append("{\"type\":\"about:blank\",\"title\":").append(quote(title))
				.append(",\"status\":").append(status.value());
		if (detail != null) {
			json.append(",\"detail\":").append(quote(detail));
		}
		json.append(",\"instance\":").append(quote(path))
				.append(",\"requestId\":").append(quote(requestId)).append('}');
		response.setStatusCode(status);
		response.getHeaders().setContentType(MediaType.APPLICATION_PROBLEM_JSON);
		DataBuffer body = response.bufferFactory().wrap(json.toString().getBytes(StandardCharsets.UTF_8));
		return response.writeWith(Mono.just(body));
	}

	/** A JSON string literal; the path comes from the client, so everything below 0x20 and quotes are escaped. */
	private static String quote(String value) {
		StringBuilder out = new StringBuilder(value.length() + 2).append('"');
		for (int i = 0; i < value.length(); i++) {
			char c = value.charAt(i);
			switch (c) {
				case '"' -> out.append("\\\"");
				case '\\' -> out.append("\\\\");
				default -> {
					if (c < 0x20 || c == '\u2028' || c == '\u2029') {
						out.append(String.format("\\u%04x", (int) c));
					}
					else {
						out.append(c);
					}
				}
			}
		}
		return out.append('"').toString();
	}
}
