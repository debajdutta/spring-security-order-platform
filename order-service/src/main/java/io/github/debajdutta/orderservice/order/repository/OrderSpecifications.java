package io.github.debajdutta.orderservice.order.repository;

import io.github.debajdutta.orderservice.order.domain.Order;
import io.github.debajdutta.orderservice.order.domain.OrderStatus;
import io.github.debajdutta.orderservice.order.domain.Region;
import org.springframework.data.jpa.domain.Specification;

import java.util.Set;

/**
 * Reusable query conditions for orders ({@link Specification}: one condition each, combined with {@code and}).
 * <p>
 * Why the data-access filter is a condition in the query, not a filter afterwards: the database returns only the
 * rows the caller may see, so paging and {@code totalElements} are right and no other region's row is ever loaded.
 * Filtering the result in Java ({@link org.springframework.security.access.prepost.PostFilter @PostFilter}) gets both wrong; see {@code OrderService.recent()}.
 */
public final class OrderSpecifications {

    private OrderSpecifications() {
    }

    /** {@code o.status = :status} */
    public static Specification<Order> hasStatus(OrderStatus status) {
        return (root, query, cb) -> cb.equal(root.get("status"), status);
    }

    /** {@code o.region in (:regions)}; the caller must not pass an empty set (empty {@code IN ()} is invalid SQL). */
    public static Specification<Order> inRegions(Set<Region> regions) {
        return (root, query, cb) -> root.get("region").in(regions);
    }
}
