package io.github.debajdutta.orderservice.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;

import java.io.IOException;

/**
 * 401 and 403 responses in the same RFC 9457 Problem Details JSON as every other API error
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
     * 401 ({@link org.springframework.security.web.AuthenticationEntryPoint AuthenticationEntryPoint}): no credentials, wrong credentials, or a disabled account.
     * Keeps the standard "WWW-Authenticate: Basic" header that tells clients how to authenticate.
     */
    static AuthenticationEntryPoint unauthorized() {
        return (request, response, ex) -> {
            response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Basic realm=\"order-service\"");
            write(request, response, 401, "Unauthorized",
                    "Authentication is required: send valid credentials (HTTP Basic).");
        };
    }

    /** 403 ({@link org.springframework.security.web.access.AccessDeniedHandler AccessDeniedHandler}): the user is known, but their role does not allow this operation. */
    static AccessDeniedHandler forbidden() {
        return (request, response, ex) -> write(request, response, 403, "Forbidden",
                "You are signed in, but your role does not allow this operation.");
    }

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
