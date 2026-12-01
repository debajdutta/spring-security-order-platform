package io.github.debajdutta.orderservice.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.access.hierarchicalroles.RoleHierarchy;
import org.springframework.security.access.hierarchicalroles.RoleHierarchyImpl;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;

import static io.github.debajdutta.orderservice.security.Roles.ADMIN;
import static io.github.debajdutta.orderservice.security.Roles.READER;
import static io.github.debajdutta.orderservice.security.Roles.WRITER;

/**
 * Our own security rules for the API. Declaring a
 * {@link org.springframework.security.web.SecurityFilterChain SecurityFilterChain} bean replaces
 * Spring Boot's default one.
 *
 * Important: a custom chain starts from nothing. Without
 * {@link org.springframework.security.config.annotation.web.builders.HttpSecurity#authorizeHttpRequests(org.springframework.security.config.Customizer) authorizeHttpRequests(...)} there is
 * no access check at all, and without
 * {@link org.springframework.security.config.annotation.web.builders.HttpSecurity#oauth2ResourceServer(org.springframework.security.config.Customizer) oauth2ResourceServer(...)} nothing reads
 * the token, so the API would be completely open. Every protection below must be declared explicitly.
 *
 * The API is an OAuth2 <b>resource server</b>: it doesn't know passwords. Users sign in at the
 * authorization server (our auth-server; later Microsoft Entra ID), which issues a signed JWT access
 * token. Each request carries it as "Authorization: Bearer &lt;token&gt;". Spring Security verifies
 * the signature with the issuer's public keys (found via spring.security.oauth2.resourceserver.jwt.issuer-uri),
 * the issuer and the expiry; {@link TokenAuthorities} turns the token's roles and scopes into authorities.
 * The user is the token's subject ("sub", e.g. "penn").
 * This class only decides what each role may do, so changing who issues the tokens does not change these rules.
 *
 * How a request is handled:
 *   - Stateless: no HTTP session; the client sends the token on every request.
 *   - CSRF protection off: CSRF defends browser sessions (cookies sent automatically).
 *     With no session and a token on each request, that attack does not apply.
 *   - No or invalid token (bad signature, expired, wrong issuer) -> 401 with "WWW-Authenticate: Bearer".
 *     Valid token but role not allowed -> 403. Both as Problem Details JSON (ProblemDetailsSecurityHandlers).
 *   - The authenticated user is available to the rest of the app through the
 *     {@link org.springframework.security.core.context.SecurityContext SecurityContext}
 *     (SecurityContextActorProvider fills createdBy / updatedBy with the token's subject).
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
 * Scopes (what the client app may do) are in the token but not checked yet.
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
                // Bearer tokens: verify the JWT, build authorities from its roles and scopes;
                // our 401 handler for missing, invalid or expired tokens...
                .oauth2ResourceServer(resourceServer -> resourceServer
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(tokenAuthenticationConverter()))
                        .authenticationEntryPoint(ProblemDetailsSecurityHandlers.unauthorized()))
                // ...and for all other 401/403 decisions taken by the access rules above
                .exceptionHandling(e -> e
                        .authenticationEntryPoint(ProblemDetailsSecurityHandlers.unauthorized())
                        .accessDeniedHandler(ProblemDetailsSecurityHandlers.forbidden()));
        return http.build();
    }

    /**
     * Builds the {@link org.springframework.security.core.Authentication Authentication} for a verified token:
     * principal name = the "sub" claim (Spring's default), authorities from {@link TokenAuthorities}.
     */
    static JwtAuthenticationConverter tokenAuthenticationConverter() {
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(new TokenAuthorities());
        return converter;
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
