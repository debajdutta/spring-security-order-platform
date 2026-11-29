package io.github.debajdutta.orderservice.security;

/**
 * Role names stored in app_user_roles (who has which role) and checked by SecurityConfig (what each role may do).
 * Spring stores a role as the authority "ROLE_" + name, e.g. ROLE_READER; hasRole("READER") checks that.
 */
public final class Roles {

    private Roles() {
    }

    /** Read and search orders. */
    public static final String READER = "READER";
    /** Create orders, replace them and change their status. Includes READER (role hierarchy). */
    public static final String WRITER = "WRITER";
    /** Delete orders and view ops endpoints. Includes WRITER and READER (role hierarchy). */
    public static final String ADMIN = "ADMIN";
}
