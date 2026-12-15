package io.github.debajdutta.authserver;

import java.nio.file.Path;
import java.security.interfaces.RSAPublicKey;

import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.jwk.source.JWKSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ApplicationContext;

import io.github.debajdutta.authserver.security.SigningKeyConfig;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Where the token signing key comes from (see {@link SigningKeyConfig}), checked by starting only that configuration,
 * which is quick enough to start several times per test:
 * a configured keystore gives the same key on every start; a configured but unusable keystore stops startup;
 * no keystore gives a generated key and a WARN.
 */
@ExtendWith(OutputCaptureExtension.class)
class SigningKeyTests {

	private static final String PASSWORD = "test-store-password";

	private final ApplicationContextRunner app = new ApplicationContextRunner()
			.withUserConfiguration(SigningKeyConfig.class);

	@TempDir
	Path dir;

	@Test
	void keystoreGivesTheSameKeyOnEveryStart(CapturedOutput output) throws Exception {
		Path keystore = TestKeystores.create(dir, "signing-key.p12", PASSWORD);
		RSAPublicKey expected = TestKeystores.publicKey(keystore, PASSWORD);
		// RFC 7638 thumbprint of the public key: what the kid must be
		String thumbprint = new RSAKey.Builder(expected).build().computeThumbprint().toString();

		String[] properties = {
				"app.security.signing-key.location=" + keystore,
				"app.security.signing-key.password=" + PASSWORD };
		RSAKey[] keys = new RSAKey[2];
		for (int start = 0; start < 2; start++) {   // two starts, like a restart
			int index = start;
			app.withPropertyValues(properties).run(context -> {
				assertThat(context).hasNotFailed();
				keys[index] = signingKey(context);
			});
		}

		assertThat(keys[0].toRSAPublicKey()).isEqualTo(expected);           // the key from the file
		assertThat(keys[1].toRSAPublicKey()).isEqualTo(expected);           // ... again after a restart
		assertThat(keys[0].getKeyID()).isEqualTo(thumbprint).isEqualTo(keys[1].getKeyID());
		assertThat(keys[0].isPrivate()).isTrue();                           // can sign
		assertThat(output).contains("Signing key loaded from keystore (kid=" + thumbprint + ")")
				.doesNotContain(PASSWORD);
	}

	@Test
	void missingKeystoreStopsStartup() {
		app.withPropertyValues("app.security.signing-key.location=" + dir.resolve("missing.p12"),
						"app.security.signing-key.password=" + PASSWORD)
				.run(context -> assertThat(context).hasFailed()
						.getFailure().rootCause()
						.hasMessageContaining("Signing keystore not found")
						.hasMessageContaining("create-signing-key.sh"));
	}

	@Test
	void wrongPasswordStopsStartup() {
		Path keystore = TestKeystores.create(dir, "signing-key.p12", PASSWORD);
		app.withPropertyValues("app.security.signing-key.location=" + keystore,
						"app.security.signing-key.password=wrong-password")
				.run(context -> assertThat(context).hasFailed()
						.getFailure()
						.hasStackTraceContaining("wrong password (SIGNING_KEYSTORE_PASSWORD)")
						.hasStackTraceContaining("Cannot open signing keystore")
						.hasStackTraceContaining(keystore.getFileName().toString()));
	}

	@Test
	void wrongAliasStopsStartup() {
		Path keystore = TestKeystores.create(dir, "signing-key.p12", PASSWORD);
		app.withPropertyValues("app.security.signing-key.location=" + keystore,
						"app.security.signing-key.password=" + PASSWORD,
						"app.security.signing-key.alias=other")
				.run(context -> assertThat(context).hasFailed()
						.getFailure().hasStackTraceContaining("no RSA key pair under alias 'other'"));
	}

	@Test
	void withoutKeystoreAKeyIsGeneratedWithAWarning(CapturedOutput output) {
		app.run(context -> {
			assertThat(context).hasNotFailed();
			RSAKey key = signingKey(context);
			assertThat(key.isPrivate()).isTrue();
			assertThat(key.getKeyID()).isEqualTo(key.computeThumbprint().toString());
		});
		assertThat(output).contains("WARN").contains("Tokens won't survive a restart");
	}

	private static RSAKey signingKey(ApplicationContext context) {
		JWKSource<?> source = context.getBean(JWKSource.class);
		assertThat(source).isInstanceOf(ImmutableJWKSet.class);
		var keys = ((ImmutableJWKSet<?>) source).getJWKSet().getKeys();
		assertThat(keys).hasSize(1);
		return keys.get(0).toRSAKey();
	}
}
