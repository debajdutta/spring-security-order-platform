package io.github.debajdutta.gateway.bff;

import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.cert.X509Certificate;
import java.security.interfaces.RSAPublicKey;
import java.util.Collections;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.util.Base64URL;
import org.springframework.boot.ssl.SslBundle;

/**
 * The gateway's own key pair and certificate (SSL bundle {@value #BUNDLE}, from {@code certs/dev/gateway.crt/.key}):
 * the gateway proves who it is to Microsoft Entra ID by signing a short-lived JWT with this key (RFC 7523
 * {@code private_key_jwt}) instead of sending a client secret. Entra only ever sees the certificate (uploaded by
 * {@code infra/entra}); the private key stays on the gateway's machine.
 * <p>
 * The key must be RSA: Entra application credentials are RSA keys. The JWT header names the certificate by its
 * thumbprint; Microsoft's documents disagree on which form Entra reads (SHA-256 {@code x5t#S256} in the current
 * one, SHA-1 {@code x5t} in older ones and in reports from the field), so both are sent. SHA-1 here only names the
 * certificate; the signature itself is RS256.
 */
public final class GatewayIdentity {

	public static final String BUNDLE = "gateway-identity";

	private final RSAKey signingKey;

	private final String sha1Thumbprint;

	private final X509Certificate certificate;

	private GatewayIdentity(RSAKey signingKey, String sha1Thumbprint, X509Certificate certificate) {
		this.signingKey = signingKey;
		this.sha1Thumbprint = sha1Thumbprint;
		this.certificate = certificate;
	}

	public static GatewayIdentity from(SslBundle bundle) {
		try {
			KeyStore store = bundle.getStores().getKeyStore();
			if (store == null) {
				throw new IllegalStateException("SSL bundle " + BUNDLE + " has no key store (certificate + private key)");
			}
			String alias = keyAlias(store, bundle.getKey().getAlias());
			String password = bundle.getKey().getPassword();
			PrivateKey key = (PrivateKey) store.getKey(alias, password == null ? null : password.toCharArray());
			X509Certificate certificate = (X509Certificate) store.getCertificate(alias);
			if (!(certificate.getPublicKey() instanceof RSAPublicKey publicKey)) {
				throw new IllegalStateException("SSL bundle " + BUNDLE
						+ " must hold an RSA key: Entra application credentials are RSA (run certs/generate-dev-certs.sh)");
			}
			byte[] der = certificate.getEncoded();
			RSAKey jwk = new RSAKey.Builder(publicKey)
					.privateKey(key)
					.keyUse(KeyUse.SIGNATURE)
					.algorithm(JWSAlgorithm.RS256)
					// Spring's encoder copies this into the JWT header as x5t#S256
					.x509CertSHA256Thumbprint(Base64URL.encode(MessageDigest.getInstance("SHA-256").digest(der)))
					.build();
			String sha1 = Base64URL.encode(MessageDigest.getInstance("SHA-1").digest(der)).toString();
			return new GatewayIdentity(jwk, sha1, certificate);
		}
		catch (GeneralSecurityException ex) {
			throw new IllegalStateException("Can't read the gateway's key from SSL bundle " + BUNDLE, ex);
		}
	}

	private static String keyAlias(KeyStore store, String configured) throws GeneralSecurityException {
		if (configured != null) {
			return configured;
		}
		for (String alias : Collections.list(store.aliases())) {
			if (store.isKeyEntry(alias)) {
				return alias;
			}
		}
		throw new IllegalStateException("SSL bundle " + BUNDLE + " holds no private key");
	}

	/** Public and private key, with the certificate's SHA-256 thumbprint. */
	public RSAKey signingKey() {
		return signingKey;
	}

	/** The certificate's SHA-1 thumbprint, base64url: the JWT header's {@code x5t}. */
	public String sha1Thumbprint() {
		return sha1Thumbprint;
	}

	public X509Certificate certificate() {
		return certificate;
	}
}
