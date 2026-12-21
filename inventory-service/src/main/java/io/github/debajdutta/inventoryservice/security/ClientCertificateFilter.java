package io.github.debajdutta.inventoryservice.security;

import java.io.IOException;
import java.security.cert.X509Certificate;
import java.util.Set;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.authentication.preauth.x509.SubjectX500PrincipalExtractor;
import org.springframework.security.web.authentication.preauth.x509.X509PrincipalExtractor;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * <b>Which workload is calling</b>, from its TLS client certificate, and whether it may call this service.
 * <p>
 * Three checks, three questions (the first and the last are not done here):
 * <pre>
 *   1. TLS handshake      is this one of our workloads?   a certificate from our CA (server.ssl.client-auth=need):
 *                                                         no certificate or another CA, and the connection fails
 *                                                         before any HTTP request exists
 *   2. this filter        which workload, and is it       the certificate's CN must be in app.mtls.allowed-workloads,
 *                         allowed here?                   else 403
 *   3. the access token   what may it do?                 signature, issuer, audience, scope (SecurityConfig)
 * </pre>
 * The CN is trustworthy because only our CA's certificates get through the handshake. The workload name is kept as
 * a request attribute for the access log ({@code workload=order-service}); it is not an {@code Authentication}:
 * Spring's {@code http.x509()} would make the certificate the request's identity and compete with the token, while
 * here the certificate says <em>who is calling</em> and the token <em>what it may do</em>; both are needed.
 * <p>
 * Fail closed: a request without a certificate (only possible if TLS were misconfigured, or in MockMvc tests) gets
 * 403 too. Logged at WARN: the workload name and the path, never certificate contents.
 */
final class ClientCertificateFilter extends OncePerRequestFilter {

	/** The workload name, for {@link AccessLogFilter}. */
	static final String WORKLOAD_ATTRIBUTE = ClientCertificateFilter.class.getName() + ".workload";

	/** Where the servlet container puts the verified client certificate chain (Servlet specification). */
	private static final String CERTIFICATES_ATTRIBUTE = "jakarta.servlet.request.X509Certificate";

	private static final Logger log = LoggerFactory.getLogger(ClientCertificateFilter.class);

	private final Set<String> allowedWorkloads;

	/** Spring Security's reader for the subject's CN. */
	private final X509PrincipalExtractor names = new SubjectX500PrincipalExtractor();

	ClientCertificateFilter(MtlsProperties properties) {
		this.allowedWorkloads = Set.copyOf(properties.allowedWorkloads());
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		String workload = workload(request);
		request.setAttribute(WORKLOAD_ATTRIBUTE, workload);
		if (workload == null) {
			log.warn("Request without a client certificate: path={} -> 403", LogSafe.value(request.getRequestURI()));
			ProblemDetailsSecurityHandlers.problem(request, response, 403, "Forbidden",
					"A client certificate from the platform CA is required.");
			return;
		}
		if (!allowedWorkloads.contains(workload)) {
			log.warn("Client certificate not allowed: workload={} path={} -> 403", LogSafe.value(workload),
					LogSafe.value(request.getRequestURI()));
			ProblemDetailsSecurityHandlers.problem(request, response, 403, "Forbidden",
					"This workload is not allowed to call inventory-service.");
			return;
		}
		chain.doFilter(request, response);
	}

	/** The CN of the client certificate (the first in the chain), or null when there is none or it has no CN. */
	private String workload(HttpServletRequest request) {
		if (!(request.getAttribute(CERTIFICATES_ATTRIBUTE) instanceof X509Certificate[] certificates)
				|| certificates.length == 0) {
			return null;
		}
		try {
			return String.valueOf(names.extractPrincipal(certificates[0]));
		}
		catch (AuthenticationException ex) {
			return null;
		}
	}
}
