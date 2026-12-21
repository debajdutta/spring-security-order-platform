package io.github.debajdutta.gateway.edge;

import java.util.concurrent.atomic.AtomicBoolean;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.cloud.gateway.support.ServerWebExchangeUtils;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

/**
 * One line per request, for every answer the gateway gives (routed, 404, 503, 504):
 * <pre>
 *   INFO  GET /api/v1/orders -&gt; 200 (15 ms) route=orders user=entra:a48466a0-... request=3f2a...
 *   INFO  GET /api/v1/orders -&gt; 200 (12 ms) route=orders user=- request=7d4e...
 *   INFO  GET /internal/x -&gt; 404 (2 ms) route=- user=- request=9c1b...
 * </pre>
 * What is logged: the method, the <b>path</b> (never the query string: it is input and can carry personal data),
 * the status, the duration, the route id, the signed-in user ({@link CallerFilter}: {@code -} without a gateway
 * session, also for API clients sending their own bearer token, which only order-service validates) and the request id
 * ({@link RequestIdFilter}). Never headers, cookies or
 * tokens. The path goes through {@link LogSafe} (it comes from the client).
 * <p>
 * The line is written when the response is committed ({@code beforeCommit}), so the status is final, also for
 * answers written by {@link UpstreamErrorHandler} after the filter chain failed. A request the client cancels before
 * any answer is logged with status {@code -}.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
class AccessLogFilter implements WebFilter {

	private static final Logger log = LoggerFactory.getLogger(AccessLogFilter.class);

	@Override
	public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
		long start = System.nanoTime();
		AtomicBoolean logged = new AtomicBoolean();
		exchange.getResponse().beforeCommit(() -> {
			write(exchange, start, logged);
			return Mono.empty();
		});
		return chain.filter(exchange).doFinally(signal -> write(exchange, start, logged));
	}

	private static void write(ServerWebExchange exchange, long start, AtomicBoolean logged) {
		if (!logged.compareAndSet(false, true)) {
			return;
		}
		HttpStatusCode status = exchange.getResponse().getStatusCode();
		Route route = exchange.getAttribute(ServerWebExchangeUtils.GATEWAY_ROUTE_ATTR);
		log.info("{} {} -> {} ({} ms) route={} user={} request={}", exchange.getRequest().getMethod(),
				LogSafe.value(exchange.getRequest().getPath().value()), status == null ? "-" : status.value(),
				(System.nanoTime() - start) / 1_000_000, route == null ? "-" : route.getId(),
				LogSafe.value(exchange.getAttributeOrDefault(CallerFilter.ATTRIBUTE, "-")),
				exchange.getAttributeOrDefault(RequestIdFilter.ATTRIBUTE, "-"));
	}
}
