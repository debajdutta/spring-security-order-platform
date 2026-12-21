package io.github.debajdutta.inventoryservice.security;

import java.io.IOException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.server.resource.web.BearerTokenAuthenticationEntryPoint;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;

/**
 * 401 and 403 as RFC 9457 Problem Details JSON, like every other error of this API. They are decided inside the
 * security filter chain, before any controller, so a {@code @RestControllerAdvice} never sees them.
 */
final class ProblemDetailsSecurityHandlers {

	private ProblemDetailsSecurityHandlers() {
	}

	/**
	 * 401: no token, or one that is invalid, expired, from another issuer, or not meant for this service (wrong
	 * {@code aud}). Spring's {@link BearerTokenAuthenticationEntryPoint} adds the RFC 6750 challenge
	 * ({@code WWW-Authenticate: Bearer error="invalid_token", ...}); the reason also goes to the access log.
	 */
	static AuthenticationEntryPoint unauthorized() {
		BearerTokenAuthenticationEntryPoint bearerChallenge = new BearerTokenAuthenticationEntryPoint();
		bearerChallenge.setRealmName("inventory-service");
		return (request, response, ex) -> {
			request.setAttribute(AccessLogFilter.AUTH_ERROR_ATTRIBUTE, ex.getMessage());
			bearerChallenge.commence(request, response, ex);
			problem(request, response, 401, "Unauthorized",
					"Authentication is required: send a valid access token issued for inventory-service.");
		};
	}

	/** 403: a valid token whose scopes or roles don't cover this operation (e.g. order-service changing stock). */
	static AccessDeniedHandler forbidden() {
		return (request, response, ex) -> problem(request, response, 403, "Forbidden",
				"The access token is valid, but its scopes or roles do not allow this operation.");
	}

	/** Writes a Problem Details body; also used by {@link ClientCertificateFilter} for a workload that isn't allowed. */
	static void problem(HttpServletRequest request, HttpServletResponse response, int status, String title,
			String detail) throws IOException {
		response.setStatus(status);
		response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
		response.getWriter().write("{\"type\":\"about:blank\",\"title\":\"" + json(title) + "\",\"status\":" + status
				+ ",\"detail\":\"" + json(detail) + "\",\"instance\":\"" + json(request.getRequestURI()) + "\"}");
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
