package io.github.debajdutta.authserver.security;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.JdbcUserDetailsManager;
import org.springframework.stereotype.Component;

/**
 * Creates the demo users at startup, <b>only those that are missing</b>:
 * <pre>
 *   paige  READER   read orders
 *   penn   WRITER   create orders, change the ones he created
 *   ada    ADMIN    everything, including delete
 *   noah   (none)   can sign in, but the API will allow him nothing
 * </pre>
 * Existing users are never changed, so the database is the source of truth: a user disabled or a role changed in
 * SQL stays that way after a restart. A deleted demo user comes back on the next start. All get the demo password
 * {@code app.security.demo-password} (from {@code APP_USER_PASSWORD}, default {@code password}), stored as a hash.
 * <p>
 * Implemented as a Spring Boot {@link ApplicationRunner}: it runs once the application is started, after
 * {@code schema.sql} has created the tables. Logs the number of users, never passwords or hashes:
 * {@code Users: 4 in database (created 4)}.
 */
@Component
public class DemoUserSeeder implements ApplicationRunner {

	private static final Logger log = LoggerFactory.getLogger(DemoUserSeeder.class);

	private final JdbcUserDetailsManager users;
	private final JdbcTemplate jdbc;
	private final PasswordEncoder encoder;
	private final String demoPassword;

	DemoUserSeeder(JdbcUserDetailsManager users, JdbcTemplate jdbc, PasswordEncoder encoder,
			@Value("${app.security.demo-password}") String demoPassword) {
		this.users = users;
		this.jdbc = jdbc;
		this.encoder = encoder;
		this.demoPassword = demoPassword;
	}

	@Override
	public void run(ApplicationArguments args) {
		seed();
	}

	/** Creates the missing demo users; returns how many were created. Public for tests. */
	public int seed() {
		int created = 0;
		for (UserDetails user : demoUsers()) {
			if (!users.userExists(user.getUsername())) {
				users.createUser(user);
				created++;
			}
		}
		Integer total = jdbc.queryForObject("SELECT COUNT(*) FROM users", Integer.class);
		log.info("Users: {} in database (created {})", total, created);
		return created;
	}

	private List<UserDetails> demoUsers() {
		String hash = encoder.encode(demoPassword);   // one hash, shared: the same demo password for everyone
		return List.of(
				User.withUsername("paige").password(hash).roles(Roles.READER).build(),
				User.withUsername("penn").password(hash).roles(Roles.WRITER).build(),
				User.withUsername("ada").password(hash).roles(Roles.ADMIN).build(),
				User.withUsername("noah").password(hash).roles().build());
	}
}
