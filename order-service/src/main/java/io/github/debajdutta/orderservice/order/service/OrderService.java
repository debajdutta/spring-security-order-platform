package io.github.debajdutta.orderservice.order.service;

import io.github.debajdutta.orderservice.common.exception.BusinessRuleException;
import io.github.debajdutta.orderservice.common.exception.ResourceNotFoundException;
import io.github.debajdutta.orderservice.common.web.CurrentActorProvider;
import io.github.debajdutta.orderservice.inventory.StockCheck;
import io.github.debajdutta.orderservice.order.domain.Order;
import io.github.debajdutta.orderservice.order.domain.OrderStatus;
import io.github.debajdutta.orderservice.order.dto.OrderDtos.CreateOrderRequest;
import io.github.debajdutta.orderservice.order.dto.OrderDtos.OrderResponse;
import io.github.debajdutta.orderservice.order.dto.OrderDtos.UpdateOrderRequest;
import io.github.debajdutta.orderservice.order.repository.OrderRepository;
import io.github.debajdutta.orderservice.order.repository.OrderSpecifications;
import io.github.debajdutta.orderservice.security.DataScope;
import io.github.debajdutta.orderservice.security.DataScopeProvider;
import io.github.debajdutta.orderservice.security.LogSafe;
import io.github.debajdutta.orderservice.security.MaskingPolicy;
import io.github.debajdutta.orderservice.security.OrderAccessDeniedHandler;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.access.prepost.PostAuthorize;
import org.springframework.security.access.prepost.PostFilter;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.access.prepost.PreFilter;
import org.springframework.security.authorization.method.HandleAuthorizationDenied;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

/**
 * Business logic for orders. Controllers stay thin; transactions and rules live here.
 *
 * Access is checked at four levels:
 *   - URL rules in security/SecurityConfig: which role (and app scope) may call which endpoint at all.
 *   - {@link org.springframework.security.access.prepost.PreAuthorize @PreAuthorize} on methods below: rules that need the order's data
 *     ("a WRITER may change only orders they created; an ADMIN may change any").
 *     On the service, not the controller, so they apply whatever calls the method.
 *     The ownership check runs before the method body; a denial becomes a 403 (GlobalExceptionHandler).
 *   - Data-level access: which orders the caller may see at all, by region ({@link DataScopeProvider}).
 *     Lists filter in the query ({@link #list}); a single order outside the caller's regions answers 404, as if it
 *     didn't exist ({@link #get} with {@link PostAuthorize @PostAuthorize}, changes with {@code @PreAuthorize}, both through
 *     {@link OrderAccessDeniedHandler}); {@link #recent} and {@link #bulkConfirm} demonstrate
 *     {@link PostFilter @PostFilter} and {@link PreFilter @PreFilter} and their limits.
 *   - Field-level access: every response is built by {@link OrderResponseMapper}, which masks the customer's name for
 *     callers who may not see it ({@link MaskingPolicy}); sorting the list by it is refused for them.
 *
 * Logging: identifiers only, so a line can be traced without exposing data.
 *   - The order by its id (and region, status): {@code Created order id=101 region=EU by=penn}.
 *   - The caller by the token's subject ({@code penn}, or {@code entra:<oid>} for Entra users), through
 *     {@link LogSafe} (one line, bounded), like every value that comes from a token or request.
 *   - Never the customer's name, the product, amounts or request bodies. To see them, look the order up by its id
 *     (API as a WRITER/ADMIN, or the database); see "Personal data never goes into logs" in the README.
 */
@Slf4j
@Service
@RequiredArgsConstructor // constructor injection for final fields
@Transactional(readOnly = true)
public class OrderService {

    private final OrderRepository repository;
    private final CurrentActorProvider actorProvider;
    private final DataScopeProvider dataScope;
    private final OrderResponseMapper responses;
    private final MaskingPolicy masking;
    private final StockCheck stockCheck;

    /**
     * Changing an order: in the caller's regions (else 404), and theirs unless ADMIN (else 403).
     * Both {@code @orderAccess} checks are true for an id that doesn't exist, so the method runs and answers 404.
     */
    static final String IN_SCOPE_AND_OWN = "@orderAccess.inScope(#id) and "
            + "(hasRole('ADMIN') or @orderAccess.isCreator(#id, authentication))";

    /**
     * One page of the orders the caller may see: the optional status and the caller's regions are conditions in the
     * same query ({@link OrderSpecifications}), so paging and {@code totalElements} count only visible orders.
     * An ADMIN sees all regions; a caller without grants gets an empty page (no query: {@code IN ()} is invalid SQL).
     */
    public Page<OrderResponse> list(OrderStatus status, Pageable pageable) {
        if (pageable.getSort().getOrderFor("customerName") != null) {
            masking.checkMayQueryCustomer();   // sorting by a field the caller sees masked would reveal it
        }
        DataScope scope = dataScope.current();
        if (!scope.unrestricted() && scope.regions().isEmpty()) {
            log.debug("Listing orders for {}: no regions granted, empty page", LogSafe.value(actorProvider.currentActor()));
            return Page.empty(pageable);
        }
        List<Specification<Order>> conditions = new ArrayList<>();
        if (status != null) {
            conditions.add(OrderSpecifications.hasStatus(status));
        }
        if (!scope.unrestricted()) {
            conditions.add(OrderSpecifications.inRegions(scope.regions()));
        }
        log.debug("Listing orders for {} within {}", LogSafe.value(actorProvider.currentActor()), scope);
        return responses.toResponses(repository.findAll(Specification.allOf(conditions), pageable));
    }

    /**
     * <b>{@link PostFilter @PostFilter} demonstration</b> ({@code GET /api/v1/orders/recent}): loads the 10 newest
     * orders of ALL regions, then Spring Security removes those outside the caller's regions from the returned list
     * ({@code filterObject} = each element). Correct, but note the cost, which is why {@link #list} filters in the
     * query instead: every row is loaded first; the caller gets fewer than 10 (only the visible part of the newest
     * 10, not "my 10 newest"); the expression runs once per element (here a grant lookup each time); and it can't
     * work on a {@link org.springframework.data.domain.Page Page}. Fine for a small, bounded list as a last safety net, never as the main data filter.
     * The list must be mutable: Spring Security removes elements from it.
     */
    @PostFilter("@dataScope.current().allows(filterObject.region())")
    public List<OrderResponse> recent() {
        return responses.toResponses(repository.findTop10ByOrderByIdDesc());
    }

    /**
     * <b>{@link PreFilter @PreFilter} demonstration</b> ({@code POST /api/v1/orders/bulk-confirm}): before the
     * method runs, Spring Security removes from {@code ids} every order the caller may not change
     * ({@code @orderAccess.canChange}: in their regions, and their own unless ADMIN). Then each remaining CREATED
     * order is confirmed. Weakness: the removal is silent, so the response must say what was actually done (the
     * controller reports requested vs confirmed); the expression runs once per element (an order and a grant lookup
     * each). Returns the confirmed ids.
     */
    @Transactional
    @PreFilter("@orderAccess.canChange(filterObject, authentication)")
    public List<Long> bulkConfirm(List<Long> ids) {
        List<Long> confirmed = new ArrayList<>();
        for (Long id : ids) {
            repository.findById(id).filter(order -> order.getStatus() == OrderStatus.CREATED).ifPresent(order -> {
                order.setStatus(OrderStatus.CONFIRMED);
                order.setUpdatedBy(actorProvider.currentActor());
                confirmed.add(order.getId());
            });
        }
        log.info("Bulk confirm by {}: {} allowed after @PreFilter, confirmed {}", LogSafe.value(actorProvider.currentActor()),
                ids.size(), confirmed);
        return confirmed;
    }

    /**
     * One order, if it is in the caller's regions. {@link PostAuthorize @PostAuthorize} checks the returned order
     * (read-only, so nothing has happened when it denies); outside the caller's regions the answer is 404, exactly
     * as for an id that doesn't exist ({@link OrderAccessDeniedHandler}).
     */
    @PostAuthorize("@dataScope.current().allows(returnObject.region())")
    @HandleAuthorizationDenied(handlerClass = OrderAccessDeniedHandler.class)
    public OrderResponse get(Long id) {
        return responses.toResponse(findOrThrow(id));
    }

    /**
     * Only in one of the caller's regions; otherwise 403 (the region is the caller's own input: nothing is hidden).
     * <p>
     * Then the stock check (phase 7): inventory-service is asked, with order-service's own token, whether the product
     * is in stock ({@link StockCheck}); not enough → 409, inventory unusable → 503, and no order either way.
     * The order is in this sequence: region rule first (a caller who may not create here learns nothing about stock),
     * then the stock check, then the save.
     * <p>
     * {@code NOT_SUPPORTED}: no database transaction around the HTTP call, so a slow inventory-service never holds a
     * database connection (the class default would open one for the whole method). The save runs in its own short
     * transaction ({@code repository.save} is transactional).
     * <p>
     * Known limit: check-then-act. Two orders for the last unit can both pass the check; reserving stock (decrement
     * with compensation) would close that, and is not part of 7.1.
     */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @PreAuthorize("@dataScope.current().allows(#req.region())")
    public OrderResponse create(CreateOrderRequest req) {
        stockCheck.requireInStock(req.product(), req.quantity());
        Order order = Order.create(req.customerName(), req.product(), req.quantity(), req.unitPrice(), req.region(),
                actorProvider.currentActor());
        Order saved = repository.save(order);
        // id and region identify the order; the customer's name and the product stay out of the log
        log.info("Created order id={} region={} by={}", saved.getId(), saved.getRegion(), LogSafe.value(saved.getCreatedBy()));
        return responses.toResponse(saved);
    }

    @Transactional
    @PreAuthorize(IN_SCOPE_AND_OWN)
    @HandleAuthorizationDenied(handlerClass = OrderAccessDeniedHandler.class)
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
        return responses.toResponse(repository.saveAndFlush(order));
    }

    /**
     * Changes the order's status if the transition is allowed.
     *
     * <p>Rule ({@link #IN_SCOPE_AND_OWN}, same on {@code replace(...)}): the order is in the caller's regions, and it's
     * theirs or they're an ADMIN. Outside their regions → 404, not theirs → 403 ({@link OrderAccessDeniedHandler}).
     *
     * <p>How the {@link PreAuthorize @PreAuthorize} expression works:
     * it is a SpEL expression, evaluated at runtime by the method-security proxy before this method
     * runs. Names are resolved against Spring Security's root object,
     * {@link org.springframework.security.access.expression.method.MethodSecurityExpressionRoot}
     * (see it, and its parent {@link org.springframework.security.access.expression.SecurityExpressionRoot},
     * for all built-in names):
     * <ul>
     *   <li>{@code hasRole('ADMIN')}: a method on the root object (role hierarchy applies)</li>
     *   <li>{@code authentication}: resolved to the root's
     *       {@link org.springframework.security.access.expression.SecurityExpressionRoot#getAuthentication()},
     *       the logged-in user from the {@link org.springframework.security.core.context.SecurityContext SecurityContext}. A fixed name, not a parameter we declare; no type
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
    @PreAuthorize(IN_SCOPE_AND_OWN)
    @HandleAuthorizationDenied(handlerClass = OrderAccessDeniedHandler.class)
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
        return responses.toResponse(repository.saveAndFlush(order));
    }

    @Transactional
    public void delete(Long id) {
        Order order = findOrThrow(id);
        repository.delete(order);
        log.info("Deleted order id={} by={}", id, LogSafe.value(actorProvider.currentActor()));
    }

    private Order findOrThrow(Long id) {
        return repository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Order", id));
    }
}
