package io.github.debajdutta.orderservice.security.user;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsPasswordService;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Where Spring Security gets users from: the database.
 *
 * At login (HTTP Basic), Spring Security's DaoAuthenticationProvider calls loadUserByUsername,
 * then checks the password sent by the client against the stored hash using the PasswordEncoder bean,
 * and checks the account flags (enabled, ...). We only load and convert; we never compare passwords here.
 *
 * Being the only UserDetailsService bean, it replaces any default user from Spring Boot.
 *
 * Also a UserDetailsPasswordService: Spring Boot hands it to DaoAuthenticationProvider, which calls
 * updatePassword(...) after a successful login whenever the stored hash is outdated
 * (PasswordEncoder.upgradeEncoding returns true, e.g. {bcrypt} while the default is {argon2}).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DatabaseUserDetailsService implements UserDetailsService, UserDetailsPasswordService {

    private final AppUserRepository repository;

    @Override
    public UserDetails loadUserByUsername(String username) {
        AppUser user = repository.findByUsername(username)
                // Spring turns this into a generic "Bad credentials" 401, so callers can't tell
                // whether the user or the password was wrong (no username enumeration).
                .orElseThrow(() -> new UsernameNotFoundException("No user " + username));
        return User.withUsername(user.getUsername())
                .password(user.getPasswordHash())
                .roles(user.getRoles().toArray(String[]::new)) // READER -> authority ROLE_READER
                .disabled(!user.isEnabled())
                .build();
    }

    /**
     * Stores the upgraded hash. newEncodedPassword is already hashed with the default algorithm
     * (Argon2id) from the password the user just typed; we never see or store the plain password.
     */
    @Override
    @Transactional
    public UserDetails updatePassword(UserDetails user, String newEncodedPassword) {
        AppUser appUser = repository.findByUsername(user.getUsername())
                .orElseThrow(() -> new UsernameNotFoundException("No user " + user.getUsername()));
        appUser.changePasswordHash(newEncodedPassword);
        // Log only the algorithm id, never the hash or the password
        log.info("Upgraded password hash for '{}' to {}", user.getUsername(),
                newEncodedPassword.substring(0, newEncodedPassword.indexOf('}') + 1));
        return User.withUserDetails(user).password(newEncodedPassword).build();
    }
}
