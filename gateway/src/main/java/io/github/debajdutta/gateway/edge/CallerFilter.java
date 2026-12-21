package io.github.debajdutta.gateway.edge;

import java.security.Principal;

import org.springframework.core.annotation.Order;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

/**
 * Notes who is signed in at the gateway, for the access line ({@link AccessLogFilter}): {@code entra:<oid>} for a
 * session from the BFF sign-in (the registration id + the user's object ID, the same form order-service logs), nothing
 * otherwise. Order 0 runs after Spring Security's filter chain (-100), which is where the session's user becomes
 * known; the access log itself runs first, so it reads the value from an exchange attribute when it writes the line.
 */
@Component
@Order(0)
class CallerFilter implements WebFilter {

	static final String ATTRIBUTE = CallerFilter.class.getName() + ".user";

	@Override
	public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
		return exchange.getPrincipal()
				.doOnNext(principal -> exchange.getAttributes().put(ATTRIBUTE, name(principal)))
				.then(Mono.defer(() -> chain.filter(exchange)));
	}

	private static String name(Principal principal) {
		if (principal instanceof OAuth2AuthenticationToken token) {
			return token.getAuthorizedClientRegistrationId() + ":" + token.getName();
		}
		return principal.getName();
	}
}
