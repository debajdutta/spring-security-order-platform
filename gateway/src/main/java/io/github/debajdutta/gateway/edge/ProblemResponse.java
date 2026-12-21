package io.github.debajdutta.gateway.edge;

import java.nio.charset.StandardCharsets;

import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * Writes the RFC 9457 Problem Details bodies the gateway answers with itself (upstream failures, sign-in errors):
 * {@code type}, {@code title}, {@code status}, an optional fixed {@code detail}, the {@code instance} (the request
 * path) and the {@code requestId} ({@link RequestIdFilter}), so a user's error report leads straight to the log line.
 * Callers pass fixed texts only, never an exception's message.
 */
public final class ProblemResponse {

	private ProblemResponse() {
	}

	public static Mono<Void> write(ServerWebExchange exchange, HttpStatusCode status, String title, String detail) {
		ServerHttpResponse response = exchange.getResponse();
		String path = exchange.getRequest().getPath().value();
		String requestId = exchange.getAttributeOrDefault(RequestIdFilter.ATTRIBUTE, "-");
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
