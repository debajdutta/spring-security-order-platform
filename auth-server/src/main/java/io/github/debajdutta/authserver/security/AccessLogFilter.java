package io.github.debajdutta.authserver.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;

/**
 * One INFO line per request to the authorization server, on the logger {@value #LOGGER}:
 * <pre>
 * GET  /oauth2/authorize -> 302 (8 ms) response_type=code client_id=postman scope=openid orders.read redirect=http://localhost:9000/login
 * POST /login -> 302 (95 ms) redirect=http://localhost:9000/oauth2/authorize
 * GET  /oauth2/authorize -> 302 (6 ms) response_type=code client_id=postman scope=openid orders.read redirect=https://oauth.pstmn.io/v1/callback
 * POST /oauth2/token -> 200 (40 ms) grant_type=authorization_code client_id=postman
 * POST /oauth2/token -> 401 (3 ms) grant_type=client_credentials client=order-batch
 * </pre>
 * Together with {@link SecurityEventLog} (who signed in, which token was issued) this shows the whole flow
 * request by request: the authorize redirect to the login page, the sign-in, the code redirect, the token request.
 * <p>
 * <b>An authorization server handles secrets</b>, so only an allow-list of harmless parameters is logged
 * ({@code grant_type}, {@code response_type}, {@code client_id}, {@code scope}); never {@code client_secret},
 * {@code code}, {@code code_verifier}, {@code refresh_token}, {@code password} or tokens. Redirects are logged
 * without their query string, which carries the authorization code. For HTTP Basic client authentication only
 * the client id (the part before ":") is shown. Every logged value goes through {@link LogSafe} (no forged
 * log lines from caller-supplied values).
 * <p>
 * Registered as a servlet filter ahead of Spring Security ({@link Order} highest precedence), so it also sees
 * requests that security rejects (401) and the final status of every response. {@code /actuator/health} is skipped.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class AccessLogFilter extends OncePerRequestFilter {

	static final String LOGGER = "io.github.debajdutta.authserver.access";
	private static final List<String> SAFE_PARAMETERS = List.of("grant_type", "response_type", "client_id", "scope");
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
		}
		finally {
			long ms = (System.nanoTime() - start) / 1_000_000;
			log.info("{} {} -> {} ({} ms){}", request.getMethod(), request.getRequestURI(), response.getStatus(), ms,
					details(request, response));
		}
	}

	private static String details(HttpServletRequest request, HttpServletResponse response) {
		StringBuilder out = new StringBuilder();
		for (String name : SAFE_PARAMETERS) {
			String value = request.getParameter(name);
			if (value != null) {
				out.append(' ').append(name).append('=').append(LogSafe.value(value));
			}
		}
		String basicClient = basicAuthClientId(request);
		if (basicClient != null) {
			out.append(" client=").append(LogSafe.value(basicClient));
		}
		String location = response.getHeader(HttpHeaders.LOCATION);
		if (location != null) {
			int query = location.indexOf('?');
			out.append(" redirect=").append(LogSafe.value(query < 0 ? location : location.substring(0, query)));
		}
		return out.toString();
	}

	/** The client id from "Authorization: Basic base64(id:secret)"; the secret is never kept. */
	private static String basicAuthClientId(HttpServletRequest request) {
		String header = request.getHeader(HttpHeaders.AUTHORIZATION);
		if (header == null || !header.regionMatches(true, 0, "Basic ", 0, 6)) {
			return null;
		}
		try {
			String decoded = new String(Base64.getDecoder().decode(header.substring(6).trim()), StandardCharsets.UTF_8);
			int colon = decoded.indexOf(':');
			return colon < 0 ? decoded : decoded.substring(0, colon);
		}
		catch (IllegalArgumentException notBase64) {
			return "(unreadable)";
		}
	}
}
