package io.github.debajdutta.orderservice.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.access.hierarchicalroles.RoleHierarchy;
import org.springframework.security.access.hierarchicalroles.RoleHierarchyImpl;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

import static io.github.debajdutta.orderservice.security.Roles.ADMIN;
import static io.github.debajdutta.orderservice.security.Roles.READER;
import static io.github.debajdutta.orderservice.security.Roles.WRITER;

/**
 * Our own security rules for the API. Declaring a SecurityFilterChain bean replaces
 * Spring Boot's default one (form login + HTTP Basic + CSRF + "everything authenticated").
 *
 * Important: a custom chain starts from nothing. Without authorizeHttpRequests(...) there is
 * no access check at all, and without httpBasic(...) nothing reads the credentials, so the
 * API would be completely open. Every protection below must be declared explicitly.
 *
 * Users and their roles: InMemoryUsersConfig (paige READER, penn WRITER, ada ADMIN, noah no role).
 *
 * How a request is handled:
 *   - Stateless: no HTTP session; the client sends credentials on every request.
 *   - CSRF protection off: CSRF defends browser sessions (cookies sent automatically).
 *     With no session and credentials on each request, that attack does not apply,
 *     and leaving it on rejects every POST/PUT/PATCH/DELETE.
 *   - HTTP Basic only: no login form or redirect.
 *   - Not authenticated (no or wrong credentials) -> 401. Authenticated but role not allowed -> 403.
 *
 * Access rules (checked top to bottom, first match wins):
 *   /actuator/health                     public (load balancers and Kubernetes probes)
 *   /error                               public, so a real error status is not hidden behind a 401
 *   /actuator/**                         ADMIN
 *   GET            /api/{v}/orders/**    READER   (list, get one, search)
 *   POST           /api/{v}/orders       WRITER   (create)
 *   PUT, PATCH     /api/{v}/orders/**    WRITER   (replace, change status)
 *   DELETE         /api/{v}/orders/**    ADMIN
 *   anything else                        denied: a new endpoint must get a rule before it can be called
 *
 * Role hierarchy: ADMIN includes WRITER, WRITER includes READER, so each user needs one role only.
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
                        .requestMatchers("/actuator/**").hasRole(ADMIN)
                        .requestMatchers(HttpMethod.GET, "/api/*/orders", "/api/*/orders/**").hasRole(READER)
                        .requestMatchers(HttpMethod.POST, "/api/*/orders").hasRole(WRITER)
                        .requestMatchers(HttpMethod.PUT, "/api/*/orders/**").hasRole(WRITER)
                        .requestMatchers(HttpMethod.PATCH, "/api/*/orders/**").hasRole(WRITER)
                        .requestMatchers(HttpMethod.DELETE, "/api/*/orders/**").hasRole(ADMIN)
                        .anyRequest().denyAll())
                .httpBasic(Customizer.withDefaults());
        return http.build();
    }

    /**
     * ADMIN > WRITER > READER. Spring Security picks up a RoleHierarchy bean automatically and
     * applies it to hasRole(...) checks: ada (ADMIN) passes WRITER and READER rules, penn (WRITER) passes READER.
     */
    @Bean
    RoleHierarchy roleHierarchy() {
        return RoleHierarchyImpl.withDefaultRolePrefix()
                .role(ADMIN).implies(WRITER)
                .role(WRITER).implies(READER)
                .build();
    }
}
