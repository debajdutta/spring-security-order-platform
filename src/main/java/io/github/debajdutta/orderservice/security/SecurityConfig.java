package io.github.debajdutta.orderservice.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Our own security rules for the API. Declaring a SecurityFilterChain bean replaces
 * Spring Boot's default one (form login + HTTP Basic + CSRF + "everything authenticated").
 *
 * Important: a custom chain starts from nothing. Without authorizeHttpRequests(...) there is
 * no access check at all, and without httpBasic(...) nothing reads the credentials, so the
 * API would be completely open. Every protection below must be declared explicitly.
 *
 * Users: a single fixed user "dev" from application.properties (spring.security.user.*),
 * password from APP_USER_PASSWORD. Spring Boot creates it as an in-memory user.
 * No roles yet, so any authenticated user may call any endpoint.
 *
 * Current rules:
 *   - Stateless: no HTTP session; the client sends credentials on every request.
 *   - CSRF protection off: CSRF defends browser sessions (cookies sent automatically).
 *     With no session and credentials on each request, that attack does not apply,
 *     and leaving it on rejects every POST/PUT/PATCH/DELETE.
 *   - HTTP Basic only: no login form or redirect; API clients get 401 when not authenticated.
 *   - /actuator/health is public (load balancers and Kubernetes probes call it without credentials).
 *   - /error is public, so a real error status (e.g. 403) is not hidden behind a 401
 *     when Spring Boot forwards it to its error page.
 *   - Everything else requires an authenticated user (any user, no roles yet).
 */
@Configuration
public class SecurityConfig {

    @Bean
    SecurityFilterChain apiSecurity(HttpSecurity http) throws Exception {
        http
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/actuator/health", "/actuator/health/**").permitAll()
                        .requestMatchers("/error").permitAll()
                        .anyRequest().authenticated())
                .httpBasic(Customizer.withDefaults());
        return http.build();
    }
}
