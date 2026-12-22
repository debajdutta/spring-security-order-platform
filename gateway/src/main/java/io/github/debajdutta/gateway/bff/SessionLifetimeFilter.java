package io.github.debajdutta.gateway.bff;

import java.time.Duration;
import java.time.Instant;

import io.github.debajdutta.gateway.edge.LogSafe;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.web.server.context.WebSessionServerSecurityContextRepository;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import org.springframework.web.server.WebSession;
import reactor.core.publisher.Mono;

/**
 * Absolute session lifetime ({@code app.bff.session.absolute-timeout}, default 8 hours): a session older than that
 * ends, however active it is. Spring Boot only offers an idle timeout ({@code server.reactive.session.timeout});
 * OWASP's Session Management Cheat Sheet recommends both, so a stolen session cookie stops working within a known
 * time even if it is used constantly.
 * <p>
 * Runs before Spring Security's filter chain (order -100), so an expired session is gone before the user's sign-in is
 * read from it: the request goes on without a session (no token is added; order-service answers 401).
 */
@Component
@Order(-101)
@Profile("entra")
class SessionLifetimeFilter implements WebFilter {

	private static final Logger log = LoggerFactory.getLogger(SessionLifetimeFilter.class);

	private final Duration absoluteTimeout;

	SessionLifetimeFilter(@Value("${app.bff.session.absolute-timeout:8h}") Duration absoluteTimeout) {
		this.absoluteTimeout = absoluteTimeout;
	}

	@Override
	public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
		return exchange.getSession()
				.flatMap(session -> isTooOld(session) ? end(session) : Mono.empty())
				.then(Mono.defer(() -> chain.filter(exchange)));
	}

	private boolean isTooOld(WebSession session) {
		return session.isStarted() && session.getCreationTime().plus(absoluteTimeout).isBefore(Instant.now());
	}

	private Mono<Void> end(WebSession session) {
		SecurityContext context = session.getAttribute(
				WebSessionServerSecurityContextRepository.DEFAULT_SPRING_SECURITY_CONTEXT_ATTR_NAME);
		String user = context != null && context.getAuthentication() instanceof OAuth2AuthenticationToken token
				? token.getAuthorizedClientRegistrationId() + ":" + LogSafe.value(token.getName()) : "-";
		log.info("Session ended: older than {} user={}", absoluteTimeout, user);
		return session.invalidate();
	}
}
