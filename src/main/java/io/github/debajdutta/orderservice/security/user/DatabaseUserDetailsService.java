package io.github.debajdutta.orderservice.security.user;

import lombok.RequiredArgsConstructor;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

/**
 * Where Spring Security gets users from: the database.
 *
 * At login (HTTP Basic), Spring Security's
 * {@link org.springframework.security.authentication.dao.DaoAuthenticationProvider DaoAuthenticationProvider} calls loadUserByUsername,
 * then checks the password sent by the client against the stored hash using the
 * {@link org.springframework.security.crypto.password.PasswordEncoder PasswordEncoder} bean,
 * and checks the account flags (enabled, ...). We only load and convert; we never compare passwords here.
 *
 * Being the only {@link org.springframework.security.core.userdetails.UserDetailsService UserDetailsService} bean, it replaces any default user from Spring Boot.
 */
@Service
@RequiredArgsConstructor
public class DatabaseUserDetailsService implements UserDetailsService {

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
}
