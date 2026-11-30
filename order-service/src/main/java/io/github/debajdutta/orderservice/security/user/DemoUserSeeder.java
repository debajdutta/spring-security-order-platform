package io.github.debajdutta.orderservice.security.user;

import io.github.debajdutta.orderservice.security.Roles;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.util.Set;

/**
 * Inserts the demo personas on startup (an {@link org.springframework.boot.ApplicationRunner ApplicationRunner}) if they don't exist yet:
 *   paige  READER   read orders
 *   penn   WRITER   create / change orders
 *   ada    ADMIN    everything, including delete
 *   noah   (none)   can log in, but every endpoint returns 403 (except public health)
 *
 * Existing users are never changed, so edits made in the database (a new role, enabled = false,
 * another password hash) survive restarts. The demo password (APP_USER_PASSWORD) is only used
 * when a user is first created; changing it later does not change stored passwords.
 * Turned off with app.seed-data=false (tests do this), via
 * {@link org.springframework.boot.autoconfigure.condition.ConditionalOnProperty @ConditionalOnProperty}.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.seed-data", havingValue = "true", matchIfMissing = true)
public class DemoUserSeeder implements ApplicationRunner {

    private final AppUserRepository repository;
    private final PasswordEncoder passwordEncoder;

    @Value("${app.security.demo-password}")
    private String demoPassword;

    @Override
    public void run(ApplicationArguments args) {
        create("paige", Set.of(Roles.READER));
        create("penn", Set.of(Roles.WRITER));
        create("ada", Set.of(Roles.ADMIN));
        create("noah", Set.of());
    }

    private void create(String username, Set<String> roles) {
        if (repository.existsByUsername(username)) {
            return;
        }
        // Hash once per user; BCrypt's random salt makes every stored hash different
        repository.save(AppUser.create(username, passwordEncoder.encode(demoPassword), roles));
        log.info("Created demo user '{}' with roles {}", username, roles);
    }
}
