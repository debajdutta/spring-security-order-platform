package io.github.debajdutta.orderservice.security.user;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.HashSet;
import java.util.Set;

/**
 * A user account stored in the database (tables app_users and app_user_roles).
 *
 * Deliberately NOT implementing Spring Security's UserDetails: this entity is our data model,
 * and DatabaseUserDetailsService converts it into Spring's User at login. That keeps the
 * persistence model free of security-framework types. (A common shortcut is to let the entity
 * implement UserDetails directly; it works, but couples the two.)
 */
@Entity
@Table(name = "app_users") // "users" is a reserved word in some databases
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // required by JPA
public class AppUser {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 50)
    private String username;

    /**
     * Encoded password with its algorithm id, e.g. "{argon2}$argon2id$v=19$..." (new) or
     * "{bcrypt}$2a$10$..." (older, upgraded on next login). Never the plain-text password.
     * Length: {argon2} hashes are ~105 characters ({bcrypt} ~68); 255 leaves room for stronger
     * parameters or other algorithms later.
     */
    @Column(name = "password_hash", nullable = false, length = 255)
    private String passwordHash;

    /** A disabled account cannot log in at all (401), whatever its roles. */
    @Setter
    @Column(nullable = false)
    private boolean enabled = true;

    /**
     * Role names without the ROLE_ prefix (READER, WRITER, ADMIN), one row per role in app_user_roles.
     * EAGER: roles are always needed at login, and loading happens outside a web transaction.
     */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "app_user_roles", joinColumns = @JoinColumn(name = "user_id"))
    @Column(name = "role", nullable = false, length = 30)
    private Set<String> roles = new HashSet<>();

    public static AppUser create(String username, String passwordHash, Set<String> roles) {
        AppUser user = new AppUser();
        user.username = username;
        user.passwordHash = passwordHash;
        user.roles = new HashSet<>(roles);
        return user;
    }

    /** Replace the stored hash, e.g. when an outdated hash is upgraded at login. Takes an already-encoded value. */
    public void changePasswordHash(String newPasswordHash) {
        this.passwordHash = newPasswordHash;
    }

    @Override
    public String toString() {
        return "AppUser{id=" + id + ", username=" + username + ", roles=" + roles + "}"; // never print the hash
    }
}
