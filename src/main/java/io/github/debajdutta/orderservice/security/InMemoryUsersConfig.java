package io.github.debajdutta.orderservice.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;

/**
 * Who can log in, and which roles they carry. SecurityConfig decides what each role may do.
 *
 * UserDetailsService: Spring Security calls loadUserByUsername(...) during login to fetch the
 * user, its stored password hash and its authorities. Declaring our own bean replaces the
 * single user Spring Boot would create from spring.security.user.*.
 *
 * Demo personas, held in memory for now (moved to the database in a later step):
 *   paige  READER   read orders
 *   penn   WRITER   create / change orders
 *   ada    ADMIN    everything, including delete
 *   noah   (none)   can log in, but every endpoint returns 403 (except public health)
 * roles("READER") is stored as the authority "ROLE_READER".
 * All share one demo password from APP_USER_PASSWORD (start.sh defaults it to "password").
 */
@Configuration
public class InMemoryUsersConfig {

    /**
     * Passwords are stored as hashes, never as plain text. At login Spring hashes what the client
     * sent and compares it with the stored hash.
     * The delegating encoder writes BCrypt hashes prefixed with the algorithm, e.g. "{bcrypt}$2a$10$...",
     * so stored passwords can later be migrated to a stronger algorithm without breaking old ones.
     */
    @Bean
    PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    @Bean
    UserDetailsService users(PasswordEncoder encoder, @Value("${app.security.demo-password}") String demoPassword) {
        String hash = encoder.encode(demoPassword); // BCrypt adds a random salt, so each start gives a different hash
        return new InMemoryUserDetailsManager(
                User.withUsername("paige").password(hash).roles(Roles.READER).build(),
                User.withUsername("penn").password(hash).roles(Roles.WRITER).build(),
                User.withUsername("ada").password(hash).roles(Roles.ADMIN).build(),
                User.withUsername("noah").password(hash).roles().build());
    }
}
