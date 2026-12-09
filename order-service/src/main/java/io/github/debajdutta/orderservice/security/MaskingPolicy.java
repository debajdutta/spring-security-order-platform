package io.github.debajdutta.orderservice.security;

import io.github.debajdutta.orderservice.order.domain.Region;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.hierarchicalroles.RoleHierarchy;
import org.springframework.security.authorization.AuthorizationDeniedException;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.stream.Collectors;

/**
 * Field-level access to personal data (OWASP API3, Broken Object Property Level Authorization): which callers see the
 * customer's name in full. Today the rule is by role: WRITER and above (role hierarchy, so ADMIN too) see it; a
 * READER (paige, and order-batch, which holds the Reader role) sees it masked, {@code "Jane Doe" -> "J*** D***"}.
 * <p>
 * The question takes the order's region on purpose: real privacy rules often depend on role AND where the data
 * belongs (e.g. GDPR for EU customers). A region rule ("EU names only for the creator and ADMIN") would be one more
 * condition here, not a redesign. Not built.
 * <p>
 * Masking the output is not enough on its own: a Reader who could <b>filter or sort</b> by the hidden value could
 * reconstruct it (try "a", "an", "ann"...). {@link #checkMayQueryCustomer()} closes that: 403 for such a query.
 * <p>
 * What is deliberately <b>not</b> masked: {@code createdBy} / {@code updatedBy} (employees' identities; masking them
 * is an option for production, but here they are what the ownership rules are about) and the actor in logs
 * ("who did what" is the audit trail). Customer data never goes into any log, at any level.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MaskingPolicy {

    private static final String UNMASKED_ROLE = "ROLE_" + Roles.WRITER;

    private final RoleHierarchy roleHierarchy;

    /** Does the current caller see the customer's name of an order in this region masked? */
    public boolean masksCustomerName(Region region) {
        return !hasWriterRights(currentAuthentication());
    }

    /**
     * Filtering or sorting by the customer's name is only for callers who see it: otherwise the masked value could be
     * reconstructed through the query. Throws 403 (and logs a WARN: probing a hidden field) for everyone else.
     */
    public void checkMayQueryCustomer() {
        Authentication auth = currentAuthentication();
        if (!hasWriterRights(auth)) {
            log.warn("Reader {} tried to filter or sort by customer -> 403", LogSafe.value(auth == null ? null : auth.getName()));
            throw new AuthorizationDeniedException("Filtering or sorting by customer requires the WRITER role",
                    new AuthorizationDecision(false));
        }
    }

    /** {@code "Jane Doe" -> "J*** D***"}: the first letter of each word, so the field is visibly masked. */
    public static String mask(String value) {
        if (value == null || value.isBlank()) {
            return value;
        }
        return Arrays.stream(value.trim().split("\\s+"))
                .map(word -> word.charAt(0) + "***")
                .collect(Collectors.joining(" "));
    }

    private boolean hasWriterRights(Authentication auth) {
        if (auth == null || !auth.isAuthenticated()) {
            return false;
        }
        return roleHierarchy.getReachableGrantedAuthorities(auth.getAuthorities()).stream()
                .map(GrantedAuthority::getAuthority).anyMatch(UNMASKED_ROLE::equals);
    }

    private static Authentication currentAuthentication() {
        return SecurityContextHolder.getContext().getAuthentication();
    }
}
