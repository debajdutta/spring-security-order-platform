package io.github.debajdutta.orderservice.security;

import io.github.debajdutta.orderservice.order.repository.OrderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Data-level access checks for orders, used from {@link org.springframework.security.access.prepost.PreAuthorize @PreAuthorize} expressions as "@orderAccess".
 *
 * Role rules (SecurityConfig) answer "may a WRITER change orders at all?". This answers
 * "may THIS user change THIS order?", which needs the order's data, so it can't be a URL rule:
 * {@link #isCreator} (ownership, for {@code @PreAuthorize}) and {@link #canChange} (region and ownership, for
 * {@link org.springframework.security.access.prepost.PreFilter @PreFilter} on bulk confirm).
 */
@Component("orderAccess")
@RequiredArgsConstructor
public class OrderAccess {

    private final OrderRepository repository;
    private final DataScopeProvider dataScope;

    /**
     * True if the authenticated user created the order.
     * Also true when the order doesn't exist, so the service can answer 404 instead of 403
     * (otherwise a missing order would look like "forbidden").
     */
    @Transactional(readOnly = true)
    public boolean isCreator(Long orderId, Authentication authentication) {
        return repository.findById(orderId)
                .map(order -> order.getCreatedBy().equals(authentication.getName()))
                .orElse(true);
    }

    /**
     * Is the order in one of the caller's regions? Also true when the order doesn't exist, so the service can answer
     * 404 as for any missing id.
     */
    @Transactional(readOnly = true)
    public boolean inScope(Long orderId) {
        return repository.findById(orderId).map(order -> dataScope.current().allows(order.getRegion())).orElse(true);
    }

    /**
     * May the caller change this order? It exists, it's in one of the caller's regions, and it's theirs (or they're
     * an ADMIN). Used by {@link org.springframework.security.access.prepost.PreFilter @PreFilter} on bulk confirm: orders for which this is false are dropped from the
     * request. Unlike {@link #isCreator}, a missing order is false (there is nothing to change).
     */
    @Transactional(readOnly = true)
    public boolean canChange(Long orderId, Authentication authentication) {
        boolean admin = authentication.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_" + Roles.ADMIN));
        return repository.findById(orderId)
                .filter(order -> dataScope.current().allows(order.getRegion()))
                .filter(order -> admin || authentication.getName().equals(order.getCreatedBy()))
                .isPresent();
    }
}
