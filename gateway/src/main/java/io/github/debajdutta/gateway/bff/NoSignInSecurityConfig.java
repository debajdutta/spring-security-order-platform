package io.github.debajdutta.gateway.bff;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.web.server.SecurityWebFilterChain;

/**
 * Without profile {@code entra} (design decision D1: everything works without an Entra tenant): no sign-in at the
 * gateway. It routes requests as they come, the caller's own bearer token included, and order-service decides.
 * <p>
 * Spring Security is on the classpath for the sign-in mode; this chain switches off what it would otherwise do by
 * default (a generated password with HTTP Basic, a login form). CSRF protection is off because nothing here is
 * authenticated by a cookie: there is no session to forge requests with.
 */
@Configuration(proxyBeanMethods = false)
@Profile("!entra")
class NoSignInSecurityConfig {

	@Bean
	SecurityWebFilterChain routingOnly(ServerHttpSecurity http) {
		return http
				.authorizeExchange(exchanges -> exchanges.anyExchange().permitAll())
				.csrf(ServerHttpSecurity.CsrfSpec::disable)
				.httpBasic(ServerHttpSecurity.HttpBasicSpec::disable)
				.formLogin(ServerHttpSecurity.FormLoginSpec::disable)
				.logout(ServerHttpSecurity.LogoutSpec::disable)
				.build();
	}
}
