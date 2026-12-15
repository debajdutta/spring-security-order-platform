package io.github.debajdutta.authserver.security;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.Key;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.proc.SecurityContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The key that signs every token, and that {@code /oauth2/jwks} publishes (its public half) so order-service can
 * verify them. This {@link JWKSource} bean replaces the one Spring Boot would create, which generates a new random
 * key at every start: tokens issued before a restart would then fail verification (order-service sees an unknown
 * {@code kid}, fetches the new key set, and still finds no matching key).
 * <ul>
 *   <li><b>Keystore configured</b> ({@link SigningKeyProperties}): the RSA key pair is loaded from the PKCS12 file,
 *       so it is the same key after every restart. Logs {@code Signing key loaded from keystore (kid=...)}.</li>
 *   <li><b>Configured but unusable</b> (file missing, wrong password, no such alias): startup fails with a message
 *       that says which. Silently falling back to a random key would hide the mistake until tokens start failing.</li>
 *   <li><b>Not configured</b>: a key is generated in memory, with a WARN that tokens won't survive a restart.
 *       Fine for tests and a first try.</li>
 * </ul>
 * The key id ({@code kid}) is the key's RFC 7638 thumbprint: computed from the public key itself, so the same key
 * always gets the same id, and a different key a different one. No id to store or keep in sync.
 * <p>
 * The private key and the password are never logged. In production the key would live in a vault or HSM
 * (Azure Key Vault, AWS KMS), and rotation would publish the new key next to the old one for a while; see the README.
 */
@Configuration
@EnableConfigurationProperties(SigningKeyProperties.class)
public class SigningKeyConfig {

	private static final Logger log = LoggerFactory.getLogger(SigningKeyConfig.class);

	@Bean
	JWKSource<SecurityContext> jwkSource(SigningKeyProperties properties) {
		RSAKey key;
		if (properties.configured()) {
			key = loadSigningKey(properties);
			log.info("Signing key loaded from keystore (kid={})", key.getKeyID());
		}
		else {
			key = generateSigningKey();
			log.warn("No signing keystore configured (SIGNING_KEYSTORE): using a key generated at startup (kid={}). "
					+ "Tokens won't survive a restart. Create one with scripts/create-signing-key.sh", key.getKeyID());
		}
		return new ImmutableJWKSet<>(new JWKSet(key));
	}

	/**
	 * Reads the RSA key pair from the PKCS12 keystore. Public (and static) so tests can load the same key without
	 * starting the application. Fails with an {@link IllegalStateException} naming the problem.
	 */
	public static RSAKey loadSigningKey(SigningKeyProperties properties) {
		Path path = Path.of(properties.location());
		if (!Files.isRegularFile(path)) {
			throw new IllegalStateException("Signing keystore not found: " + path.toAbsolutePath()
					+ ". Create it with scripts/create-signing-key.sh, or unset SIGNING_KEYSTORE to use a generated key.");
		}
		char[] password = properties.password() == null ? new char[0] : properties.password().toCharArray();
		KeyStore keyStore;
		try (InputStream in = Files.newInputStream(path)) {
			keyStore = KeyStore.getInstance("PKCS12");
			keyStore.load(in, password);
		}
		catch (IOException | GeneralSecurityException ex) {
			// A wrong password shows up as an IOException from load(); don't include the password in the message
			throw new IllegalStateException("Cannot open signing keystore " + path.toAbsolutePath()
					+ ": wrong password (SIGNING_KEYSTORE_PASSWORD) or not a PKCS12 file", ex);
		}
		try {
			Key privateKey = keyStore.getKey(properties.alias(), password);
			Certificate certificate = keyStore.getCertificate(properties.alias());
			if (!(privateKey instanceof RSAPrivateKey rsaPrivate) || certificate == null
					|| !(certificate.getPublicKey() instanceof RSAPublicKey rsaPublic)) {
				throw new IllegalStateException("Signing keystore " + path.toAbsolutePath()
						+ " has no RSA key pair under alias '" + properties.alias() + "'");
			}
			return toJwk(rsaPublic, rsaPrivate);
		}
		catch (GeneralSecurityException ex) {
			throw new IllegalStateException("Cannot read the key '" + properties.alias() + "' from signing keystore "
					+ path.toAbsolutePath(), ex);
		}
	}

	private static RSAKey generateSigningKey() {
		try {
			KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
			generator.initialize(2048);
			KeyPair pair = generator.generateKeyPair();
			return toJwk((RSAPublicKey) pair.getPublic(), (RSAPrivateKey) pair.getPrivate());
		}
		catch (GeneralSecurityException ex) {
			throw new IllegalStateException("Cannot generate a signing key", ex);
		}
	}

	private static RSAKey toJwk(RSAPublicKey publicKey, RSAPrivateKey privateKey) {
		try {
			return new RSAKey.Builder(publicKey)
					.privateKey(privateKey)
					.keyUse(KeyUse.SIGNATURE)
					.algorithm(JWSAlgorithm.RS256)
					.keyIDFromThumbprint()   // RFC 7638: kid derived from the public key
					.build();
		}
		catch (JOSEException ex) {
			throw new IllegalStateException("Cannot compute the key id", ex);
		}
	}
}
