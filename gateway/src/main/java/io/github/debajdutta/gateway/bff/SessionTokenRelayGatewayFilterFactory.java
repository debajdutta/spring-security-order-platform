package io.github.debajdutta.gateway.bff;

import org.springframework.cloud.gateway.filter.GatewayFilter;
import org.springframework.cloud.gateway.filter.factory.AbstractGatewayFilterFactory;
import org.springframework.cloud.gateway.filter.factory.TokenRelayGatewayFilterFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;

/**
 * Filter {@code SessionTokenRelay} (profile {@code entra}, on every route via {@code default-filters}): Spring Cloud
 * Gateway's {@code TokenRelay}, which puts the session's access token into the {@code Authorization} header (renewed
 * with the refresh token when it's about to expire), but only for requests that bring <b>no</b> {@code Authorization}
 * header of their own (design decision D2). The plain {@code TokenRelay} would overwrite a client's header whenever
 * a session exists; here a client's own bearer token always goes on unchanged, and order-service validates it.
 * <pre>
 *   own Authorization header       passed on unchanged; the session isn't used
 *   session cookie only            the session's access token is added
 *   neither                        passed on as it is (order-service answers 401)
 * </pre>
 */
@Component
@Profile("entra")
class SessionTokenRelayGatewayFilterFactory extends AbstractGatewayFilterFactory<Object> {

	private final TokenRelayGatewayFilterFactory tokenRelay;

	SessionTokenRelayGatewayFilterFactory(TokenRelayGatewayFilterFactory tokenRelay) {
		super(Object.class);
		this.tokenRelay = tokenRelay;
	}

	@Override
	public GatewayFilter apply(Object config) {
		GatewayFilter relay = tokenRelay.apply();
		return (exchange, chain) -> exchange.getRequest().getHeaders().getFirst(HttpHeaders.AUTHORIZATION) != null
				? chain.filter(exchange)
				: relay.filter(exchange, chain);
	}
}
