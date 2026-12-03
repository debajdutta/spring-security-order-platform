package io.github.debajdutta.orderservice.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

/**
 * One INFO line per API request: who called (token subject and client app), with which rights, and the result.
 * <pre>
 * GET /api/v1/orders -> 200 (12 ms) sub=paige client=postman roles=[READER] scopes=[openid, orders.read]
 * GET /api/v1/orders -> 401 (2 ms) sub=- reason="An error occurred while attempting to decode the Jwt: ..."
 * </pre>
 * Why: Spring Security's own DEBUG log shows what was decided but is noisy and doesn't name the caller clearly;
 * this line answers "who did what, and was it allowed?" at a glance, for debugging and as an audit trail.
 * <p>
 * Placed in the security filter chain just before the {@link
 * org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter
 * BearerTokenAuthenticationFilter}, so it wraps token validation, the access rules and the controller: when
 * the chain returns it sees the final status and the authenticated token. For a rejected token (401) the
 * reason comes from the authentication entry point (ProblemDetailsSecurityHandlers), via a request attribute.
 * <p>
 * Never logs the token itself, request bodies or query strings (they may contain personal data): only the
 * path and selected claims, each through {@link LogSafe} (no forged log lines). {@code /actuator/health} is skipped (load-balancer probes would flood the log).
 * The client is read from {@code client_id} (our auth-server, RFC 9068) or {@code azp} (Microsoft Entra ID).
 * Logger name {@value #LOGGER}: switch it off or route it separately with
 * {@code logging.level.io.github.debajdutta.orderservice.access=WARN}.
 */
public class AccessLogFilter extends OncePerRequestFilter {

    static final String LOGGER = "io.github.debajdutta.orderservice.access";
    /** Request attribute holding why authentication failed (set by the 401 entry point). */
    static final String AUTH_ERROR_ATTRIBUTE = AccessLogFilter.class.getName() + ".authError";

    private static final Logger log = LoggerFactory.getLogger(LOGGER);

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return request.getRequestURI().startsWith("/actuator/health");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        long start = System.nanoTime();
        try {
            chain.doFilter(request, response);
        } finally {
            long ms = (System.nanoTime() - start) / 1_000_000;
            log.info("{} {} -> {} ({} ms) {}", request.getMethod(), request.getRequestURI(), response.getStatus(), ms,
                    caller(request));
        }
    }

    private static String caller(HttpServletRequest request) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || auth instanceof AnonymousAuthenticationToken || !auth.isAuthenticated()) {
            Object reason = request.getAttribute(AUTH_ERROR_ATTRIBUTE);
            return reason == null ? "sub=-" : "sub=- reason=\"" + LogSafe.value(reason) + "\"";
        }
        List<String> scopes = auth.getAuthorities().stream().map(GrantedAuthority::getAuthority)
                .filter(a -> a.startsWith("SCOPE_")).map(a -> a.substring("SCOPE_".length())).toList();
        if (auth instanceof JwtAuthenticationToken token) {
            String client = token.getToken().getClaimAsString("client_id");
            if (client == null) {
                client = token.getToken().getClaimAsString("azp");
            }
            List<String> roles = token.getToken().getClaimAsStringList(TokenAuthorities.ROLES_CLAIM);
            return "sub=" + LogSafe.value(token.getName()) + " client=" + LogSafe.value(client)
                    + " roles=" + LogSafe.value(roles == null ? List.of() : roles) + " scopes=" + LogSafe.value(scopes);
        }
        return "sub=" + LogSafe.value(auth.getName()) + " scopes=" + LogSafe.value(scopes);   // e.g. a test user
    }
}
