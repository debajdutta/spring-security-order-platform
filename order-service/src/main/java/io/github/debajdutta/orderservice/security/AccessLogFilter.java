package io.github.debajdutta.orderservice.security;

import com.nimbusds.jwt.SignedJWT;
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
import java.text.ParseException;
import java.util.List;
import java.util.Map;

/**
 * One INFO line per API request: who called (the user and the client app), with which rights, and the result.
 * <pre>
 * GET /api/v1/orders -> 200 (12 ms) issuer=auth-server user=paige client=postman roles=[READER] scopes=[openid, orders.read]
 * GET /api/v1/orders -> 200 (15 ms) issuer=entra user=entra:a48466a0-... client=35da0bab-... roles=[READER] scopes=[orders.read, orders.write]
 * GET /api/v1/orders -> 401 (2 ms) user=- reason="An error occurred while attempting to decode the Jwt: ..." token(unverified): iss=https://login.microsoftonline.com/.../v2.0 kid=xH9DJH3...
 * </pre>
 * {@code issuer} is the trusted issuer's configured name ({@link TrustedIssuersProperties}): with several issuers it
 * shows at a glance which one each call came from. {@code user} is the principal: the token's {@code sub} (our
 * auth-server) or {@code entra:} + {@code oid} (Microsoft Entra ID). {@code roles} and {@code scopes} are the <b>effective</b> ones, after the
 * provider's names were translated: exactly what the access rules checked (Entra's {@code Orders.Reader} shows
 * as {@code READER}). Roles and scopes the token carried but we don't use are not listed (DEBUG log of
 * {@link TokenAuthorities}).
 * <p>
 * <b>For a rejected token (401)</b> the line also says where the token claims to come from: its {@code iss} and the
 * {@code kid} (key ID) of the key it says it was signed with. The reason alone ("no matching key(s) found") looks the
 * same for a token from the wrong issuer, from another tenant, or signed with a key the issuer has since replaced;
 * these two values tell them apart without pasting the token into a decoder. They are read <b>without verifying</b>
 * the token (it was just rejected), so they are labelled {@code unverified}, used for nothing but this log line,
 * and could be forged by whoever sent the token. Only these two values are read; never the token or other claims.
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

    /** Trusted issuer URI to its configured name. */
    private final Map<String, String> issuerNames;

    /** Without issuer names: the issuer is shown by its {@code iss}. */
    public AccessLogFilter() {
        this(Map.of());
    }

    public AccessLogFilter(Map<String, String> issuerNames) {
        this.issuerNames = Map.copyOf(issuerNames);
    }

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

    private String caller(HttpServletRequest request) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || auth instanceof AnonymousAuthenticationToken || !auth.isAuthenticated()) {
            Object reason = request.getAttribute(AUTH_ERROR_ATTRIBUTE);
            if (reason == null) {
                return "user=-";
            }
            return "user=- reason=\"" + LogSafe.value(reason) + "\"" + unverifiedOrigin(request);
        }
        List<String> scopes = withPrefix(auth, "SCOPE_");
        if (auth instanceof JwtAuthenticationToken token) {
            String client = token.getToken().getClaimAsString("client_id");
            if (client == null) {
                client = token.getToken().getClaimAsString("azp");
            }
            String iss = token.getToken().getClaimAsString("iss");
            String issuer = iss == null ? null : issuerNames.getOrDefault(iss, iss);
            return "issuer=" + LogSafe.value(issuer) + " user=" + LogSafe.value(token.getName()) + " client=" + LogSafe.value(client)
                    + " roles=" + LogSafe.value(withPrefix(auth, "ROLE_")) + " scopes=" + LogSafe.value(scopes);
        }
        return "user=" + LogSafe.value(auth.getName()) + " scopes=" + LogSafe.value(scopes);   // e.g. a test user
    }

    /**
     * " token(unverified): iss=... kid=..." for a rejected bearer token; "" when there is no bearer token.
     * The token is only parsed (Base64URL + JSON), its signature is not checked: it was just rejected.
     */
    private static String unverifiedOrigin(HttpServletRequest request) {
        String header = request.getHeader("Authorization");
        if (header == null || !header.regionMatches(true, 0, "Bearer ", 0, 7)) {
            return "";
        }
        try {
            SignedJWT token = SignedJWT.parse(header.substring(7).trim());
            return " token(unverified): iss=" + LogSafe.value(token.getJWTClaimsSet().getIssuer())
                    + " kid=" + LogSafe.value(token.getHeader().getKeyID());
        } catch (ParseException | RuntimeException e) {
            return " token(unverified): not a readable JWT";
        }
    }

    /** The authorities with this prefix, prefix removed: ROLE_READER -> READER. */
    private static List<String> withPrefix(Authentication auth, String prefix) {
        return auth.getAuthorities().stream().map(GrantedAuthority::getAuthority)
                .filter(a -> a.startsWith(prefix)).map(a -> a.substring(prefix.length())).toList();
    }
}
