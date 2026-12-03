package io.github.debajdutta.authserver.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;

/**
 * The people who can sign in at this authorization server, and the roles they carry.
 * <p>
 * Users live here now, not in the API: the authorization server checks a password once, at sign-in,
 * and issues a token; APIs only verify tokens. Spring Boot already provides the protocol endpoints
 * and the login page ({@code /login}); its only missing piece was <em>where users come from</em>,
 * which is this {@link UserDetailsService} bean. Clients ({@code postman}, {@code order-batch}) are
 * configured separately, in {@code application.properties}.
 * <p>
 * Demo personas, held in memory (storing users in a database is on the roadmap):
 * <pre>
 *   paige  READER   read orders
 *   penn   WRITER   create orders, change the ones he created
 *   ada    ADMIN    everything, including delete
 *   noah   (none)   can sign in, but the API will allow him nothing
 * </pre>
 * All share one demo password: {@code app.security.demo-password} (from {@code APP_USER_PASSWORD},
 * default {@code password}).
 */
@Configuration
public class UsersConfig {

	/**
	 * Hashes passwords, never storing plain text. The delegating encoder from
	 * {@link PasswordEncoderFactories#createDelegatingPasswordEncoder()} writes BCrypt hashes with an
	 * algorithm prefix ({@code {bcrypt}$2a$10$...}), so the algorithm can be migrated later.
	 * The same bean verifies client secrets, such as {@code order-batch}'s {@code {bcrypt}} secret.
	 */
	@Bean
	PasswordEncoder passwordEncoder() {
		return PasswordEncoderFactories.createDelegatingPasswordEncoder();
	}

	/**
	 * Where users come from. Spring Security's form login calls
	 * {@link UserDetailsService#loadUserByUsername(String)} and compares the password with the
	 * {@link PasswordEncoder}. Roles are stored as authorities ({@code roles("READER")} becomes
	 * {@code ROLE_READER}); they are not in the token yet.
	 */
	@Bean
	UserDetailsService users(PasswordEncoder encoder, @Value("${app.security.demo-password}") String demoPassword) {
		String hash = encoder.encode(demoPassword);
		return new InMemoryUserDetailsManager(
				User.withUsername("paige").password(hash).roles(Roles.READER).build(),
				User.withUsername("penn").password(hash).roles(Roles.WRITER).build(),
				User.withUsername("ada").password(hash).roles(Roles.ADMIN).build(),
				User.withUsername("noah").password(hash).roles().build());
	}
}
