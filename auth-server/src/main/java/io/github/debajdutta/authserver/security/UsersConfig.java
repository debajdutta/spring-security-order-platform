package io.github.debajdutta.authserver.security;

import java.util.List;

import javax.sql.DataSource;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.JdbcUserDetailsManager;

/**
 * The people who can sign in at this authorization server, and the roles they carry.
 * <p>
 * Users live here, not in the API: the authorization server checks a password once, at sign-in, and issues a
 * token; APIs only verify tokens. Spring Boot already provides the protocol endpoints and the login page
 * ({@code /login}); its only missing piece is <em>where users come from</em>, which is this
 * {@link UserDetailsService} bean. Clients ({@code postman}, {@code order-batch}) are configured separately, in
 * {@code application.properties}.
 * <p>
 * <b>Where:</b> the auth-server's own database ({@code auth_db}), in Spring Security's standard tables
 * {@code users (username, password, enabled)} and {@code authorities (username, authority)}
 * ({@code schema.sql}), read by {@link JdbcUserDetailsManager} with its default queries. Its own database, not
 * order-service's: each service owns its data, and the API never sees password hashes. A change in the tables
 * (disable a user, change a role) applies at the user's next sign-in, so in their next token.
 * <p>
 * The demo users are created by {@link DemoUserSeeder} when missing.
 */
@Configuration
public class UsersConfig {

	/**
	 * Given to every user at sign-in. Not a role (no {@code ROLE_} prefix), so it never goes into the token's
	 * {@code roles} claim ({@link TokenClaimsConfig} only takes {@code ROLE_*}).
	 */
	static final String USER_AUTHORITY = "USER";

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
	 * {@link UserDetailsService#loadUserByUsername(String)} (one query for the user, one for the roles) and compares
	 * the password with the {@link PasswordEncoder}. A disabled user ({@code enabled = false}) can't sign in.
	 * Roles are stored as authorities ({@code ROLE_READER}); {@link TokenClaimsConfig} puts them into the token.
	 * <p>
	 * {@link JdbcUserDetailsManager} also creates, updates and deletes users ({@link DemoUserSeeder} uses it).
	 * <p>
	 * <b>Users without a role.</b> {@link org.springframework.security.core.userdetails.jdbc.JdbcDaoImpl} (which
	 * this class extends) treats a user with no authorities at all as not found, so noah (no role on purpose) couldn't
	 * sign in. {@code addCustomAuthorities}, the hook Spring provides for this, gives every user {@link #USER_AUTHORITY}:
	 * signing in proves who you are; what you may do is the API's decision.
	 */
	@Bean
	JdbcUserDetailsManager users(DataSource dataSource) {
		return new JdbcUserDetailsManager(dataSource) {
			@Override
			protected void addCustomAuthorities(String username, List<GrantedAuthority> authorities) {
				authorities.add(new SimpleGrantedAuthority(USER_AUTHORITY));
			}
		};
	}
}
