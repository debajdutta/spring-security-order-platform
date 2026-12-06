package io.github.debajdutta.orderservice.order.service;

import io.github.debajdutta.orderservice.common.exception.BusinessRuleException;
import io.github.debajdutta.orderservice.common.exception.ResourceNotFoundException;
import io.github.debajdutta.orderservice.common.web.CurrentActorProvider;
import io.github.debajdutta.orderservice.order.domain.Order;
import io.github.debajdutta.orderservice.order.domain.OrderStatus;
import io.github.debajdutta.orderservice.order.dto.OrderDtos.CreateOrderRequest;
import io.github.debajdutta.orderservice.order.dto.OrderDtos.OrderResponse;
import io.github.debajdutta.orderservice.order.dto.OrderDtos.UpdateOrderRequest;
import io.github.debajdutta.orderservice.order.repository.OrderRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Business logic for orders. Controllers stay thin; transactions and rules live here.
 *
 * Access is checked at two levels:
 *   - URL rules in security/SecurityConfig: which role may call which endpoint at all.
 *   - {@link org.springframework.security.access.prepost.PreAuthorize @PreAuthorize} on methods below: rules that need the order's data
 *     ("a WRITER may change only orders they created; an ADMIN may change any").
 *     On the service, not the controller, so they apply whatever calls the method.
 * The ownership check runs before the method body; a denial becomes a 403 (GlobalExceptionHandler).
 */
@Slf4j
@Service
@RequiredArgsConstructor // constructor injection for final fields
@Transactional(readOnly = true)
public class OrderService {

    private final OrderRepository repository;
    private final CurrentActorProvider actorProvider;

    public Page<OrderResponse> list(OrderStatus status, Pageable pageable) {
        Page<Order> page = (status == null)
                ? repository.findAll(pageable)
                : repository.findByStatus(status, pageable);
        return page.map(OrderResponse::from);
    }

    public OrderResponse get(Long id) {
        return OrderResponse.from(findOrThrow(id));
    }

    @Transactional
    public OrderResponse create(CreateOrderRequest req) {
        Order order = Order.create(req.customerName(), req.product(), req.quantity(), req.unitPrice(), req.region(),
                actorProvider.currentActor());
        Order saved = repository.save(order);
        log.info("Created order id={} region={} by={}", saved.getId(), saved.getRegion(), saved.getCreatedBy());
        return OrderResponse.from(saved);
    }

    @Transactional
    @PreAuthorize("hasRole('ADMIN') or @orderAccess.isCreator(#id, authentication)")
    public OrderResponse replace(Long id, UpdateOrderRequest req) {
        Order order = findOrThrow(id);
        if (order.getStatus() != OrderStatus.CREATED) {
            throw new BusinessRuleException(
                    "Order " + id + " is " + order.getStatus() + "; only CREATED orders can be edited");
        }
        order.setCustomerName(req.customerName());
        order.setProduct(req.product());
        order.setQuantity(req.quantity());
        order.setUnitPrice(req.unitPrice());
        order.setUpdatedBy(actorProvider.currentActor());
        // The entity is managed, so changes would flush at commit anyway; flushing now
        // makes the response carry the incremented version and updatedAt.
        return OrderResponse.from(repository.saveAndFlush(order));
    }

    /**
     * Changes the order's status if the transition is allowed.
     *
     * <p>How the {@code @PreAuthorize} expression works (same rule as on {@code replace(...)}):
     * it is a SpEL expression, evaluated at runtime by the method-security proxy before this method
     * runs. Names are resolved against Spring Security's root object,
     * {@link org.springframework.security.access.expression.method.MethodSecurityExpressionRoot}
     * (see it, and its parent {@link org.springframework.security.access.expression.SecurityExpressionRoot},
     * for all built-in names):
     * <ul>
     *   <li>{@code hasRole('ADMIN')}: a method on the root object (role hierarchy applies)</li>
     *   <li>{@code authentication}: resolved to the root's
     *       {@link org.springframework.security.access.expression.SecurityExpressionRoot#getAuthentication()},
     *       the logged-in user from the SecurityContext. A fixed name, not a parameter we declare; no type
     *       is visible here because SpEL resolves it at runtime (it is an
     *       {@link org.springframework.security.core.Authentication})</li>
     *   <li>{@code #id}: this method's parameter {@code id}</li>
     *   <li>{@code @orderAccess}: the Spring bean named "orderAccess" ({@link io.github.debajdutta.orderservice.security.OrderAccess})</li>
     * </ul>
     * The expression then simply calls {@code orderAccess.isCreator(id, authentication)}, passing values by
     * position. The compiler doesn't check the string, so typos fail only at runtime: tests cover these paths.
     *
     * <p>Equivalent hand-written check (what the annotation saves us from writing in business code):
     * <pre>{@code
     * Authentication auth = SecurityContextHolder.getContext().getAuthentication();
     * boolean admin = auth.getAuthorities().stream()
     *         .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"));
     * if (!admin && !orderAccess.isCreator(id, auth)) {
     *     throw new AccessDeniedException("Not your order"); // -> 403
     * }
     * }</pre>
     */
    @Transactional
    @PreAuthorize("hasRole('ADMIN') or @orderAccess.isCreator(#id, authentication)")
    public OrderResponse changeStatus(Long id, OrderStatus target) {
        Order order = findOrThrow(id);
        OrderStatus current = order.getStatus();
        if (!current.canTransitionTo(target)) {
            throw new BusinessRuleException(
                    "Cannot change order " + id + " from " + current + " to " + target
                            + "; allowed: " + current.allowedNext());
        }
        order.setStatus(target);
        order.setUpdatedBy(actorProvider.currentActor());
        log.info("Order id={} status {} -> {}", id, current, target);
        return OrderResponse.from(repository.saveAndFlush(order));
    }

    @Transactional
    public void delete(Long id) {
        Order order = findOrThrow(id);
        repository.delete(order);
        log.info("Deleted order id={} by={}", id, actorProvider.currentActor());
    }

    private Order findOrThrow(Long id) {
        return repository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Order", id));
    }
}
