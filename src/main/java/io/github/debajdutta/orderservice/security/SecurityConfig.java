package io.github.debajdutta.orderservice.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.access.hierarchicalroles.RoleHierarchy;
import org.springframework.security.access.hierarchicalroles.RoleHierarchyImpl;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

import static io.github.debajdutta.orderservice.security.Roles.ADMIN;
import static io.github.debajdutta.orderservice.security.Roles.READER;
import static io.github.debajdutta.orderservice.security.Roles.WRITER;

/**
 * Our own security rules for the API. Declaring a
 * {@link org.springframework.security.web.SecurityFilterChain SecurityFilterChain} bean replaces
 * Spring Boot's default one (form login + HTTP Basic + CSRF + "everything authenticated").
 *
 * Important: a custom chain starts from nothing. Without
 * {@link org.springframework.security.config.annotation.web.builders.HttpSecurity#authorizeHttpRequests(org.springframework.security.config.Customizer) authorizeHttpRequests(...)} there is
 * no access check at all, and without
 * {@link org.springframework.security.config.annotation.web.builders.HttpSecurity#httpBasic(org.springframework.security.config.Customizer) httpBasic(...)} nothing reads the credentials, so the
 * API would be completely open. Every protection below must be declared explicitly.
 *
 * Users and their roles come from the database: user/DatabaseUserDetailsService loads them,
 * user/DemoUserSeeder creates paige (READER), penn (WRITER), ada (ADMIN) and noah (no role).
 * This class only decides what each role may do, so changing where users come from
 * (a database here; an identity provider issuing tokens elsewhere) does not change these rules.
 *
 * How a request is handled:
 *   - Stateless: no HTTP session; the client sends credentials on every request.
 *   - CSRF protection off: CSRF defends browser sessions (cookies sent automatically).
 *     With no session and credentials on each request, that attack does not apply,
 *     and leaving it on rejects every POST/PUT/PATCH/DELETE.
 *   - HTTP Basic only: no login form or redirect.
 *   - Not authenticated (no or wrong credentials) -> 401. Authenticated but role not allowed -> 403.
 *     Both are returned as Problem Details JSON (ProblemDetailsSecurityHandlers), like other API errors.
 *   - The authenticated user is available to the rest of the app through the
 *     {@link org.springframework.security.core.context.SecurityContext SecurityContext}
 *     (SecurityContextActorProvider fills createdBy / updatedBy with the username).
 *
 * Access rules (checked top to bottom, first match wins):
 *   /actuator/health                     public (load balancers and Kubernetes probes)
 *   /error                               public, so a real error status is not hidden behind a 401
 *   /actuator/**                         ADMIN
 *   GET            /api/{v}/orders/**    READER   (list, get one, search)
 *   POST           /api/{v}/orders       WRITER   (create)
 *   PUT, PATCH     /api/{v}/orders/**    WRITER   (replace, change status; only own orders, see below)
 *   DELETE         /api/{v}/orders/**    ADMIN
 *   anything else                        denied: a new endpoint must get a rule before it can be called
 *
 * Role hierarchy: ADMIN includes WRITER, WRITER includes READER, so each user needs one role only.
 *
 * These URL rules are the coarse gate. Rules that depend on the data are method-level
 * ({@link org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity @EnableMethodSecurity} + {@link org.springframework.security.access.prepost.PreAuthorize @PreAuthorize}):
 * e.g. OrderService lets a WRITER change only the
 * orders they created (security/OrderAccess), while an ADMIN may change any order.
 */
@Configuration
@EnableMethodSecurity // enables @PreAuthorize on methods (e.g. OrderService ownership rules)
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
                // Our 401 handler for failed or missing Basic credentials...
                .httpBasic(basic -> basic.authenticationEntryPoint(ProblemDetailsSecurityHandlers.unauthorized()))
                // ...and for all other 401/403 decisions taken by the access rules above
                .exceptionHandling(e -> e
                        .authenticationEntryPoint(ProblemDetailsSecurityHandlers.unauthorized())
                        .accessDeniedHandler(ProblemDetailsSecurityHandlers.forbidden()));
        return http.build();
    }

    /**
     * Passwords are stored as hashes, never as plain text. At login Spring hashes what the client
     * sent and compares it with the stored hash (a {@link org.springframework.security.crypto.password.PasswordEncoder PasswordEncoder}).
     * The {@link org.springframework.security.crypto.password.DelegatingPasswordEncoder DelegatingPasswordEncoder} writes BCrypt hashes prefixed
     * with the algorithm, e.g. "{bcrypt}$2a$10$...", so stored passwords can later be migrated to a
     * stronger algorithm without breaking old ones. Used at login and by DemoUserSeeder.
     */
    @Bean
    PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    /**
     * ADMIN > WRITER > READER. Spring Security picks up a
     * {@link org.springframework.security.access.hierarchicalroles.RoleHierarchy RoleHierarchy} bean automatically and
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
