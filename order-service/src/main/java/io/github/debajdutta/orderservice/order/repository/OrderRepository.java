package io.github.debajdutta.orderservice.order.repository;

import io.github.debajdutta.orderservice.order.domain.Order;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.List;

/**
 * Orders. {@link JpaSpecificationExecutor} lets the service compose filters (status, the caller's regions) as
 * {@link org.springframework.data.jpa.domain.Specification Specifications}: see {@code OrderSpecifications}.
 */
public interface OrderRepository extends JpaRepository<Order, Long>, JpaSpecificationExecutor<Order> {

    /** The newest orders, unfiltered: for the {@link org.springframework.security.access.prepost.PostFilter @PostFilter} demonstration ({@code GET /api/v1/orders/recent}). */
    List<Order> findTop10ByOrderByIdDesc();
}
