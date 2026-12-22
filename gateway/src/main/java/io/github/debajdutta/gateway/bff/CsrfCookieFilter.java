package io.github.debajdutta.gateway.bff;

import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.security.web.server.csrf.CsrfToken;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

/**
 * Sets the {@code XSRF-TOKEN} cookie on every answer. Spring Security creates the CSRF token lazily: only when
 * something reads it, which in a server-rendered app is the HTML form. A browser app never asks the server for a form,
 * so this filter reads the token for it. Runs after Spring Security's filter chain (order -100), which is where the
 * token is made available.
 */
@Component
@Order(1)
@Profile("entra")
class CsrfCookieFilter implements WebFilter {

	@Override
	public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
		Mono<CsrfToken> token = exchange.getAttribute(CsrfToken.class.getName());
		return token == null ? chain.filter(exchange) : token.then(Mono.defer(() -> chain.filter(exchange)));
	}
}
