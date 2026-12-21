package io.github.debajdutta.inventoryservice.security;

import java.io.IOException;
import java.util.List;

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

/**
 * One line per request, after it was handled:
 * <pre>
 *   INFO  GET /api/v1/stock -&gt; 200 (12 ms) workload=order-service client=order-service sub=order-service scopes=[inventory.read] roles=[]
 *   INFO  GET /api/v1/stock -&gt; 401 (3 ms) workload=order-service client=- reason="An error occurred while attempting to decode the Jwt: ..."
 *   INFO  GET /api/v1/stock -&gt; 403 (1 ms) workload=reporting-service client=-
 * </pre>
 * What is logged: the method, the <b>path</b> (never the query string: {@code ?product=...} is input), the status,
 * the duration, the calling <b>workload</b> (its TLS client certificate's CN, from {@link ClientCertificateFilter}),
 * and who called by identifiers from the token ({@code client_id}, {@code sub}) with its rights. Never
 * the token itself or request bodies. Every value from the token or request goes through {@link LogSafe}.
 * Logger {@value #LOGGER} (raise it to WARN to silence it). {@code /actuator/health} is skipped (probe noise).
 */
class AccessLogFilter extends OncePerRequestFilter {

	static final String LOGGER = "io.github.debajdutta.inventoryservice.access";

	/** Set by the 401 handler: why the token was rejected. */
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
		}
		finally {
			long ms = (System.nanoTime() - start) / 1_000_000;
			log.info("{} {} -> {} ({} ms) {}", request.getMethod(), LogSafe.value(request.getRequestURI()),
					response.getStatus(), ms,
					"workload=" + LogSafe.value(request.getAttribute(ClientCertificateFilter.WORKLOAD_ATTRIBUTE)) + " "
							+ caller(request));
		}
	}

	private static String caller(HttpServletRequest request) {
		Authentication auth = SecurityContextHolder.getContext().getAuthentication();
		if (auth instanceof JwtAuthenticationToken token) {
			return "client=" + LogSafe.value(token.getToken().getClaimAsString("client_id"))
					+ " sub=" + LogSafe.value(token.getName())
					+ " scopes=" + LogSafe.value(withPrefix(auth, "SCOPE_"))
					+ " roles=" + LogSafe.value(withPrefix(auth, "ROLE_"));
		}
		if (auth == null || auth instanceof AnonymousAuthenticationToken || !auth.isAuthenticated()) {
			Object reason = request.getAttribute(AUTH_ERROR_ATTRIBUTE);
			return reason == null ? "client=-" : "client=- reason=\"" + LogSafe.value(reason) + "\"";
		}
		return "user=" + LogSafe.value(auth.getName());
	}

	private static List<String> withPrefix(Authentication auth, String prefix) {
		return auth.getAuthorities().stream().map(GrantedAuthority::getAuthority)
				.filter(a -> a.startsWith(prefix)).map(a -> a.substring(prefix.length())).toList();
	}
}
