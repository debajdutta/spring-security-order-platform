package io.github.debajdutta.inventoryservice.security;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Which workloads may call this service ({@code app.mtls.*}). The TLS handshake already guarantees that the caller
 * holds a certificate from our CA ({@code server.ssl.client-auth=need}); this list decides which of those workloads
 * may use the API ({@link ClientCertificateFilter}).
 *
 * @param allowedWorkloads the certificates' common names, e.g. {@code order-service}
 */
@ConfigurationProperties("app.mtls")
public record MtlsProperties(List<String> allowedWorkloads) {

	public MtlsProperties {
		if (allowedWorkloads == null || allowedWorkloads.isEmpty()) {
			throw new IllegalStateException("app.mtls.allowed-workloads must list at least one workload");
		}
		allowedWorkloads = List.copyOf(allowedWorkloads);
	}
}
