package io.github.debajdutta.authserver.security;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Where the key that signs tokens comes from: a PKCS12 keystore file, configured as
 * {@code app.security.signing-key.location}, {@code .password} and {@code .alias}. Filled from the
 * {@code SIGNING_KEYSTORE} and {@code SIGNING_KEYSTORE_PASSWORD} environment variables ({@code .env.local}).
 * Create the keystore with {@code scripts/create-signing-key.sh}.
 * <p>
 * Without a location, a new key is generated at every start (see {@link SigningKeyConfig}).
 *
 * @param location path of the {@code .p12} file; empty = not configured
 * @param password password of the keystore (and of the key in it: PKCS12 uses one password for both)
 * @param alias    name of the key entry in the keystore
 */
@ConfigurationProperties("app.security.signing-key")
public record SigningKeyProperties(String location, String password,
		@DefaultValue("auth-server-signing") String alias) {

	/** True when a keystore location is set. */
	public boolean configured() {
		return location != null && !location.isBlank();
	}

	/** Never print the password, even if the record is logged by mistake. */
	@Override
	public String toString() {
		return "SigningKeyProperties[location=" + location + ", alias=" + alias + ", password=****]";
	}
}
