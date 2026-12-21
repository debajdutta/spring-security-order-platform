package io.github.debajdutta.gateway.edge;

import java.util.UUID;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

/**
 * Gives every request an ID: {@code X-Request-Id}, sent on to order-service and back to the caller, and logged in
 * the access log, so one request can be followed through the logs (and a user can quote it when reporting a problem).
 * <p>
 * The gateway <b>always generates</b> the ID and overwrites one sent by the client: an ID from outside could be
 * chosen to collide with someone else's, or to carry a payload into the logs. Behind a trusted load balancer that
 * already sets one, keeping that value would be the change to make.
 * <p>
 * A {@link WebFilter}, not a gateway {@code GlobalFilter}: it runs for every request, also those without a route
 * (404), so each answer carries an ID. Runs first ({@link Ordered#HIGHEST_PRECEDENCE}).
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
class RequestIdFilter implements WebFilter {

	static final String HEADER = "X-Request-Id";

	/** Where the other gateway classes read the ID from. */
	static final String ATTRIBUTE = RequestIdFilter.class.getName() + ".id";

	@Override
	public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
		String id = UUID.randomUUID().toString();
		ServerWebExchange withId = exchange.mutate()
				.request(request -> request.headers(headers -> headers.set(HEADER, id)))
				.build();
		withId.getAttributes().put(ATTRIBUTE, id);
		withId.getResponse().getHeaders().set(HEADER, id);
		return chain.filter(withId);
	}
}
