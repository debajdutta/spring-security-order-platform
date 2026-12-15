package io.github.debajdutta.authserver;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.interfaces.RSAPublicKey;
import java.util.List;

/**
 * Creates PKCS12 signing keystores for tests, with the JDK's own {@code keytool}: the same command
 * {@code scripts/create-signing-key.sh} runs, so the tests load exactly what the script produces.
 */
final class TestKeystores {

	static final String ALIAS = "auth-server-signing";

	private TestKeystores() {
	}

	/** Creates {@code dir/<name>} with a new RSA 2048 key pair under {@link #ALIAS}; returns its path. */
	static Path create(Path dir, String name, String password) {
		Path keystore = dir.resolve(name);
		String keytool = Path.of(System.getProperty("java.home"), "bin", "keytool").toString();
		ProcessBuilder command = new ProcessBuilder(List.of(keytool, "-genkeypair", "-alias", ALIAS,
				"-keyalg", "RSA", "-keysize", "2048", "-validity", "1", "-dname", "CN=test signing key",
				"-storetype", "PKCS12", "-keystore", keystore.toString(), "-storepass:env", "TEST_STORE_PASSWORD"))
				.redirectErrorStream(true);
		command.environment().put("TEST_STORE_PASSWORD", password);
		try {
			Process process = command.start();
			String output = new String(process.getInputStream().readAllBytes());
			if (process.waitFor() != 0 || !Files.isRegularFile(keystore)) {
				throw new IllegalStateException("keytool failed: " + output);
			}
			return keystore;
		}
		catch (IOException ex) {
			throw new IllegalStateException("Cannot run keytool", ex);
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException(ex);
		}
	}

	/** The public key stored in the keystore, read with plain JDK classes (independently of the app's loader). */
	static RSAPublicKey publicKey(Path keystore, String password) throws Exception {
		KeyStore store = KeyStore.getInstance("PKCS12");
		try (var in = Files.newInputStream(keystore)) {
			store.load(in, password.toCharArray());
		}
		return (RSAPublicKey) store.getCertificate(ALIAS).getPublicKey();
	}
}
