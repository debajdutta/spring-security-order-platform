package io.github.debajdutta.gateway.bff;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.cert.X509Certificate;
import java.security.interfaces.RSAPublicKey;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;

import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.operator.OperatorCreationException;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;

/**
 * A gateway certificate and RSA key for the tests, created in memory and written as PEM files to a temporary folder
 * (what {@code certs/generate-dev-certs.sh} creates for real). No key file is ever committed.
 */
final class TestCertificate {

	private final Path dir;

	private final X509Certificate certificate;

	private TestCertificate(Path dir, X509Certificate certificate) {
		this.dir = dir;
		this.certificate = certificate;
	}

	static TestCertificate gateway() {
		try {
			KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
			generator.initialize(2048); // 3072 for real; smaller here only to keep the tests fast
			KeyPair keys = generator.generateKeyPair();
			X500Name name = new X500Name("CN=gateway");
			Instant now = Instant.now();
			X509Certificate certificate = new JcaX509CertificateConverter().getCertificate(
					new JcaX509v3CertificateBuilder(name, BigInteger.valueOf(now.toEpochMilli()),
							Date.from(now.minus(Duration.ofDays(1))), Date.from(now.plus(Duration.ofDays(1))), name,
							keys.getPublic())
						.build(new JcaContentSignerBuilder("SHA256withRSA").build(keys.getPrivate())));
			Path dir = Files.createTempDirectory("gateway-certs");
			dir.toFile().deleteOnExit();
			write(dir.resolve("gateway.crt"), "CERTIFICATE", certificate.getEncoded());
			write(dir.resolve("gateway.key"), "PRIVATE KEY", keys.getPrivate().getEncoded()); // PKCS#8
			return new TestCertificate(dir, certificate);
		}
		catch (GeneralSecurityException | OperatorCreationException ex) {
			throw new IllegalStateException(ex);
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

	private static void write(Path file, String type, byte[] der) throws IOException {
		String pem = "-----BEGIN " + type + "-----\n" + Base64.getMimeEncoder(64, new byte[] { '\n' }).encodeToString(der)
				+ "\n-----END " + type + "-----\n";
		Files.writeString(file, pem, StandardCharsets.US_ASCII);
		file.toFile().deleteOnExit();
	}

	/** Value for {@code CERTS_DIR}. */
	String dir() {
		return dir.toString();
	}

	X509Certificate certificate() {
		return certificate;
	}

	RSAPublicKey publicKey() {
		return (RSAPublicKey) certificate.getPublicKey();
	}
}
