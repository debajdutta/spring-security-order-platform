package io.github.debajdutta.orderservice.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.access.hierarchicalroles.RoleHierarchy;
import org.springframework.security.access.hierarchicalroles.RoleHierarchyImpl;
import org.springframework.security.authorization.AuthorityAuthorizationManager;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.authorization.AuthorizationManagers;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;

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
 * authorization server (our auth-server, or Microsoft Entra ID with the profile "entra"), which issues a signed JWT access
 * token. Each request carries it as "Authorization: Bearer &lt;token&gt;". Spring Security verifies
 * the signature with the issuer's public keys (found via spring.security.oauth2.resourceserver.jwt.issuer-uri),
 * the issuer, the expiry and the audience (the token must be issued for this API,
 * spring.security.oauth2.resourceserver.jwt.audiences); {@link TokenAuthorities} turns the token's roles and
 * scopes into authorities, translating the provider's names into ours ({@link TokenClaimsProperties}).
 * The user is the claim configured as app.security.token.principal-claim: "sub" for our auth-server (e.g. "penn"),
 * "oid" for Microsoft Entra ID (profile "entra").
 * This class only decides what each role may do, so changing who issues the tokens does not change these rules.
 *
 * How a request is handled:
 *   - Stateless: no HTTP session; the client sends the token on every request.
 *   - CSRF protection off: CSRF defends browser sessions (cookies sent automatically).
 *     With no session and a token on each request, that attack does not apply.
 *   - No or invalid token (bad signature, expired, wrong issuer, not meant for this API) -> 401 with "WWW-Authenticate: Bearer".
 *     Valid token but role not allowed -> 403. Both as Problem Details JSON (ProblemDetailsSecurityHandlers).
 *   - Every request is logged in one line by {@link AccessLogFilter} (caller, client app, roles, scopes, status).
 *   - The authenticated user is available to the rest of the app through the
 *     {@link org.springframework.security.core.context.SecurityContext SecurityContext}
 *     (SecurityContextActorProvider fills createdBy / updatedBy with the caller: "sub", or "oid" with Entra).
 *
 * Access rules (checked top to bottom, first match wins). Order endpoints need BOTH a scope (what the
 * client app was allowed to do) AND a role (what the user may do): effective access is the intersection.
 *   /actuator/health                     public (load balancers and Kubernetes probes)
 *   /error                               public, so a real error status is not hidden behind a 401
 *   /actuator/**                         role ADMIN (operations, not part of the orders API: no scope)
 *   GET            /api/{v}/orders/**    scope orders.read  + role READER   (list, get one, search)
 *   POST           /api/{v}/orders       scope orders.write + role WRITER   (create)
 *   PUT, PATCH     /api/{v}/orders/**    scope orders.write + role WRITER   (replace, change status; only own orders, see below)
 *   DELETE         /api/{v}/orders/**    scope orders.write + role ADMIN
 *   anything else                        denied: a new endpoint must get a rule before it can be called
 *
 * Examples: penn (WRITER) through an app granted only orders.read can read but not create (403: the app
 * may not); paige (READER) through an app granted orders.write can't create either (403: the user may not).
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
@EnableConfigurationProperties(TokenClaimsProperties.class)
public class SecurityConfig {

    private static final Logger log = LoggerFactory.getLogger(SecurityConfig.class);

    @Bean
    SecurityFilterChain apiSecurity(HttpSecurity http, RoleHierarchy roleHierarchy, TokenClaimsProperties tokenClaims,
                                    @Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri:}") String issuer,
                                    @Value("${spring.security.oauth2.resourceserver.jwt.audiences:}") String audiences)
            throws Exception {
        // Once at startup: which tokens this API trusts and how it reads them (no secrets here, IDs only)
        log.info("Access tokens: issuer={}, audience={}, principal claim={}, role mapping={}, scope mapping={}, app tokens: {}",
                issuer, audiences, tokenClaims.principalClaim(),
                tokenClaims.roles().isEmpty() ? "none (names as in the token)" : tokenClaims.roles(),
                tokenClaims.scopes().isEmpty() ? "none (names as in the token)" : tokenClaims.scopes(),
                tokenClaims.appToken());
        var read = scopeAndRole("orders.read", READER, roleHierarchy);
        var write = scopeAndRole("orders.write", WRITER, roleHierarchy);
        var delete = scopeAndRole("orders.write", ADMIN, roleHierarchy);
        http
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/actuator/health", "/actuator/health/**").permitAll()
                        .requestMatchers("/error").permitAll()
                        .requestMatchers("/actuator/**").hasRole(ADMIN)
                        .requestMatchers(HttpMethod.GET, "/api/*/orders", "/api/*/orders/**").access(read)
                        .requestMatchers(HttpMethod.POST, "/api/*/orders").access(write)
                        .requestMatchers(HttpMethod.PUT, "/api/*/orders/**").access(write)
                        .requestMatchers(HttpMethod.PATCH, "/api/*/orders/**").access(write)
                        .requestMatchers(HttpMethod.DELETE, "/api/*/orders/**").access(delete)
                        .anyRequest().denyAll())
                // Bearer tokens: verify the JWT, build authorities from its roles and scopes;
                // our 401 handler for missing, invalid or expired tokens...
                .oauth2ResourceServer(resourceServer -> resourceServer
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(tokenAuthenticationConverter(tokenClaims)))
                        .authenticationEntryPoint(ProblemDetailsSecurityHandlers.unauthorized()))
                // One INFO line per request (who, which app, rights, status), wrapping token validation and the rules
                .addFilterBefore(new AccessLogFilter(), BearerTokenAuthenticationFilter.class)
                // ...and for all other 401/403 decisions taken by the access rules above
                .exceptionHandling(e -> e
                        .authenticationEntryPoint(ProblemDetailsSecurityHandlers.unauthorized())
                        .accessDeniedHandler(ProblemDetailsSecurityHandlers.forbidden()));
        return http.build();
    }

    /**
     * "The app was granted {@code scope} AND the user has {@code role}" as one rule:
     * {@link AuthorizationManagers#allOf AuthorizationManagers.allOf(...)} passes only if every check passes.
     * <p>
     * A role check built directly with {@link AuthorityAuthorizationManager#hasRole(String)} does not pick up the
     * {@link RoleHierarchy} bean (only {@code .hasRole(...)} on the rule builder does), so it is set here;
     * otherwise ADMIN would fail WRITER rules.
     */
    static AuthorizationManager<RequestAuthorizationContext> scopeAndRole(String scope, String role, RoleHierarchy roleHierarchy) {
        AuthorityAuthorizationManager<RequestAuthorizationContext> hasRole = AuthorityAuthorizationManager.hasRole(role);
        hasRole.setRoleHierarchy(roleHierarchy);
        return AuthorizationManagers.allOf(AuthorityAuthorizationManager.hasAuthority("SCOPE_" + scope), hasRole);
    }

    /**
     * Builds the {@link org.springframework.security.core.Authentication Authentication} for a verified token:
     * principal name = the configured claim ({@code sub} by default, {@code oid} with Entra), authorities from
     * {@link TokenAuthorities}. The principal name is what {@code Authentication.getName()} returns, so it is
     * the caller in the access log, {@code createdBy} / {@code updatedBy}, and the "own orders" check (OrderAccess).
     */
    static JwtAuthenticationConverter tokenAuthenticationConverter(TokenClaimsProperties tokenClaims) {
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setPrincipalClaimName(tokenClaims.principalClaim());
        converter.setJwtGrantedAuthoritiesConverter(new TokenAuthorities(tokenClaims));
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
