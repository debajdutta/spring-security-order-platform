package io.github.debajdutta.orderservice.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.core.convert.converter.Converter;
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
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationProvider;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.oauth2.server.resource.authentication.JwtIssuerAuthenticationManagerResolver;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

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
 * authorization server, which issues a signed JWT access token. Each request carries it as
 * "Authorization: Bearer &lt;token&gt;". The API trusts the token issuers configured under app.security.issuers
 * ({@link TrustedIssuersProperties}), one Spring profile per issuer: "auth-server" (the default), "entra", or both
 * ("auth-server,entra"). For each request:
 *   1. the issuer is chosen from the token's "iss" ({@link JwtIssuerAuthenticationManagerResolver}); an issuer that
 *      isn't configured -> 401 "Invalid issuer", without ever contacting it;
 *   2. the token is verified with that issuer's keys and settings: signature, "iss", expiry, audience
 *      ({@link IssuerJwtDecoders});
 *   3. it is read with that issuer's settings: who the caller is ("sub", or "oid" for Entra, with an optional prefix
 *      such as "entra:"), and its roles and scopes translated into ours ({@link TokenAuthorities}).
 * Reading "iss" before verifying is safe: it only selects which issuer's keys check the token, and step 2 checks
 * "iss" again under the signature.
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
 *     (SecurityContextActorProvider fills createdBy / updatedBy with the caller: "penn", or "entra:&lt;oid&gt;").
 *
 * Access rules (checked top to bottom, first match wins). Order endpoints need BOTH a scope (what the
 * client app was allowed to do) AND a role (what the user may do): effective access is the intersection.
 *   /actuator/health                     public (load balancers and Kubernetes probes)
 *   /error                               public, so a real error status is not hidden behind a 401
 *   /actuator/**                         role ADMIN (operations, not part of the orders API: no scope)
 *   GET            /api/{v}/orders/**    scope orders.read  + role READER   (list, get one, search)
 *   POST           /api/{v}/orders       scope orders.write + role WRITER   (create; also /bulk-confirm)
 *   PUT, PATCH     /api/{v}/orders/**    scope orders.write + role WRITER   (replace, change status; only own orders, see below)
 *   DELETE         /api/{v}/orders/**    scope orders.write + role ADMIN
 *   GET            /api/{v}/me           any valid token (who am I, which regions may I see)
 *   any            /api/{v}/admin/**     scope orders.write + role ADMIN    (region grants)
 *   anything else                        denied: a new endpoint must get a rule before it can be called
 *
 * Examples: penn (WRITER) through an app granted only orders.read can read but not create (403: the app
 * may not); paige (READER) through an app granted orders.write can't create either (403: the user may not).
 *
 * Role hierarchy: ADMIN includes WRITER, WRITER includes READER, so each user needs one role only.
 *
 * These URL rules are the coarse gate: "may you call this endpoint?". Rules that depend on the data are
 * method-level ({@link org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity @EnableMethodSecurity}),
 * in OrderService and RegionGrantService:
 *   - records: only orders in the caller's regions ({@link DataScope}, from region grants); outside them a single
 *     order answers 404 ({@link OrderAccessDeniedHandler}), lists are filtered in the query;
 *   - ownership: a WRITER changes only the orders they created ({@link OrderAccess}), an ADMIN any order;
 *   - fields: a READER sees the customer's name masked ({@link MaskingPolicy}).
 */
@Configuration
@EnableMethodSecurity // @PreAuthorize, @PostAuthorize, @PreFilter, @PostFilter: region, ownership and admin rules
@EnableConfigurationProperties(TrustedIssuersProperties.class)
public class SecurityConfig {

    private static final Logger log = LoggerFactory.getLogger(SecurityConfig.class);

    @Bean
    SecurityFilterChain apiSecurity(HttpSecurity http, RoleHierarchy roleHierarchy, TrustedIssuersProperties issuers,
                                    IssuerJwtDecoders decoders) throws Exception {
        List<TrustedIssuersProperties.Named> trusted = issuers.trusted();   // stops startup if misconfigured
        // Once at startup: which issuers this API trusts and how it reads their tokens (no secrets here, IDs only)
        trusted.forEach(issuer -> log.info("Trusted issuer '{}': {}", issuer.name(), issuer.settings()));
        var read = scopeAndRole("orders.read", READER, roleHierarchy);
        var write = scopeAndRole("orders.write", WRITER, roleHierarchy);
        var delete = scopeAndRole("orders.write", ADMIN, roleHierarchy);
        var admin = scopeAndRole("orders.write", ADMIN, roleHierarchy);
        http
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/actuator/health", "/actuator/health/**").permitAll()
                        .requestMatchers("/error").permitAll()
                        .requestMatchers("/actuator/**").hasRole(ADMIN)
                        .requestMatchers(HttpMethod.GET, "/api/*/orders", "/api/*/orders/**").access(read)
                        .requestMatchers(HttpMethod.POST, "/api/*/orders", "/api/*/orders/bulk-confirm").access(write)
                        .requestMatchers(HttpMethod.PUT, "/api/*/orders/**").access(write)
                        .requestMatchers(HttpMethod.PATCH, "/api/*/orders/**").access(write)
                        .requestMatchers(HttpMethod.DELETE, "/api/*/orders/**").access(delete)
                        // Managing region grants: ADMIN and the write scope (the service checks ADMIN again)
                        .requestMatchers("/api/*/admin/**").access(admin)
                        // Who am I: any valid token, about yourself only
                        .requestMatchers(HttpMethod.GET, "/api/*/me").authenticated()
                        .anyRequest().denyAll())
                // Bearer tokens: verify the JWT, build authorities from its roles and scopes;
                // our 401 handler for missing, invalid or expired tokens...
                .oauth2ResourceServer(resourceServer -> resourceServer
                        .authenticationManagerResolver(issuerResolver(trusted, decoders))
                        .authenticationEntryPoint(ProblemDetailsSecurityHandlers.unauthorized()))
                // One INFO line per request (issuer, who, which app, rights, status), wrapping token validation and the rules
                .addFilterBefore(new AccessLogFilter(issuerNames(trusted)), BearerTokenAuthenticationFilter.class)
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
     * Picks the {@link AuthenticationManager} for a token by its {@code iss}: one per trusted issuer, each verifying
     * with that issuer's keys ({@link IssuerJwtDecoders}) and reading with its settings. Spring's
     * {@link JwtIssuerAuthenticationManagerResolver} reads {@code iss} from the (not yet verified) token and asks us for
     * the manager; for an issuer we don't trust we return none, and it answers 401 "Invalid issuer".
     */
    static JwtIssuerAuthenticationManagerResolver issuerResolver(List<TrustedIssuersProperties.Named> trusted,
                                                                 IssuerJwtDecoders decoders) {
        Map<String, AuthenticationManager> managers = new HashMap<>();
        for (TrustedIssuersProperties.Named issuer : trusted) {
            JwtAuthenticationProvider provider = new JwtAuthenticationProvider(token -> decoders.decode(issuer, token));
            provider.setJwtAuthenticationConverter(tokenAuthenticationConverter(issuer.settings()));
            managers.put(issuer.settings().issuerUri(), provider::authenticate);
        }
        return new JwtIssuerAuthenticationManagerResolver(managers::get);
    }

    /** Issuer URI to its configured name, for the access log ({@code issuer=entra}). */
    private static Map<String, String> issuerNames(List<TrustedIssuersProperties.Named> trusted) {
        Map<String, String> names = new HashMap<>();
        trusted.forEach(issuer -> names.put(issuer.settings().issuerUri(), issuer.name()));
        return names;
    }

    /**
     * Builds the {@link org.springframework.security.core.Authentication Authentication} for a verified token of one
     * issuer: principal name = that issuer's ID prefix + its principal claim ({@code penn}; {@code entra:<oid>}),
     * authorities from {@link TokenAuthorities} with that issuer's mappings. The principal name is what
     * {@code Authentication.getName()} returns, so it is the caller in the access log, {@code createdBy} /
     * {@code updatedBy}, and the "own orders" check (OrderAccess). A token without that claim is rejected (401).
     */
    static Converter<Jwt, AbstractAuthenticationToken> tokenAuthenticationConverter(TrustedIssuersProperties.Issuer issuer) {
        TokenAuthorities authorities = new TokenAuthorities(issuer);
        return jwt -> {
            String id = jwt.getClaimAsString(issuer.principalClaim());
            if (id == null || id.isBlank()) {
                throw new InvalidBearerTokenException("The token has no '" + issuer.principalClaim() + "' claim");
            }
            return new JwtAuthenticationToken(jwt, authorities.convert(jwt), issuer.idPrefix() + id);
        };
    }

    /**
     * Requests the request firewall rejects (e.g. {@code //} in the path): one WARN line in the access log and a
     * 400 Problem Details body, instead of no trace at all. Spring Security picks up a
     * {@link org.springframework.security.web.firewall.RequestRejectedHandler RequestRejectedHandler} bean
     * automatically.
     */
    @Bean
    org.springframework.security.web.firewall.RequestRejectedHandler requestRejectedHandler() {
        return ProblemDetailsSecurityHandlers.rejected();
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
