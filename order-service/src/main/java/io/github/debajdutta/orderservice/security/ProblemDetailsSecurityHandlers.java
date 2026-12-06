package io.github.debajdutta.orderservice.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.server.resource.web.BearerTokenAuthenticationEntryPoint;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.web.firewall.RequestRejectedHandler;

import java.io.IOException;

/**
 * 400 (rejected by the request firewall), 401 and 403 responses in the same RFC 9457 Problem Details JSON as every other API error
 * (GlobalExceptionHandler). Spring Security's defaults send an empty body.
 *
 * These run inside the security filter chain, before any controller, so
 * {@link org.springframework.web.bind.annotation.RestControllerAdvice @RestControllerAdvice}
 * never sees these errors; that's why security needs its own handlers.
 */
final class ProblemDetailsSecurityHandlers {

    private ProblemDetailsSecurityHandlers() {
    }

    /**
     * 401 ({@link org.springframework.security.web.AuthenticationEntryPoint AuthenticationEntryPoint}): no token,
     * or a token that is invalid, expired or from an untrusted issuer.
     * Spring's {@link BearerTokenAuthenticationEntryPoint} sets the standard (RFC 6750) challenge,
     * e.g. {@code WWW-Authenticate: Bearer} or {@code Bearer error="invalid_token", error_description="..."};
     * we add the Problem Details body.
     */
    static AuthenticationEntryPoint unauthorized() {
        BearerTokenAuthenticationEntryPoint bearerChallenge = new BearerTokenAuthenticationEntryPoint();
        bearerChallenge.setRealmName("order-service");
        return (request, response, ex) -> {
            request.setAttribute(AccessLogFilter.AUTH_ERROR_ATTRIBUTE, ex.getMessage());   // for the access log
            bearerChallenge.commence(request, response, ex);
            write(request, response, 401, "Unauthorized",
                    "Authentication is required: send a valid access token (Authorization: Bearer <token>).");
        };
    }

    /** 403 ({@link org.springframework.security.web.access.AccessDeniedHandler AccessDeniedHandler}): the token is valid, but the user's role or the app's scopes don't allow this operation. */
    static AccessDeniedHandler forbidden() {
        return (request, response, ex) -> write(request, response, 403, "Forbidden",
                "You are signed in, but this operation is not allowed: your role, or the access granted to this application, does not cover it.");
    }

    /**
     * 400 for a request Spring Security's firewall rejects ({@link RequestRejectedHandler}): a URL that isn't
     * normalized ({@code //}, {@code /./}, {@code /../}), encoded slashes or percent signs, a semicolon, a disallowed
     * method or header characters ({@link org.springframework.security.web.firewall.StrictHttpFirewall StrictHttpFirewall}).
     * <p>
     * The firewall runs before the security filter chain, so these requests never reach the {@link AccessLogFilter}.
     * Without this handler they would leave no trace in our logs (Spring answers with a bare 500, or 400 with
     * {@code HttpStatusRequestRejectedHandler}). They are worth a WARN line: they're typical of probing (path
     * traversal, filter bypass attempts), and occasionally of a client bug, e.g. an empty path variable
     * ({@code /api/v1/orders//status}). The line uses the access logger, so all request outcomes stay in one place.
     */
    static RequestRejectedHandler rejected() {
        return (request, response, ex) -> {
            ACCESS_LOG.warn("{} {} -> 400 rejected by the request firewall: {}", LogSafe.value(request.getMethod()),
                    LogSafe.value(request.getRequestURI()), LogSafe.value(ex.getMessage()));
            write(request, response, 400, "Bad Request",
                    "The request URL or headers are not allowed (e.g. an empty path segment '//').");
        };
    }

    private static final Logger ACCESS_LOG = LoggerFactory.getLogger(AccessLogFilter.LOGGER);

    private static void write(HttpServletRequest request, HttpServletResponse response,
                              int status, String title, String detail) throws IOException {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.getWriter().write("{\"type\":\"about:blank\",\"title\":\"" + json(title)
                + "\",\"status\":" + status + ",\"detail\":\"" + json(detail)
                + "\",\"instance\":\"" + json(request.getRequestURI()) + "\"}");
    }

    /** Minimal JSON string escaping (the request path is the only external input). */
    private static String json(String s) {
        StringBuilder out = new StringBuilder(s.length());
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                default -> out.append(c < 0x20 ? String.format("\\u%04x", (int) c) : String.valueOf(c));
            }
        }
        return out.toString();
    }
}
