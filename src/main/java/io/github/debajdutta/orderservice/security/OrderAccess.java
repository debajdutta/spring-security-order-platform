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
 * "may THIS user change THIS order?", which needs the order's data, so it can't be a URL rule.
 */
@Component("orderAccess")
@RequiredArgsConstructor
public class OrderAccess {

    private final OrderRepository repository;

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
}
