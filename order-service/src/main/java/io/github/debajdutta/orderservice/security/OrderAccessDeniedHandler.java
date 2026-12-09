package io.github.debajdutta.orderservice.security;

import io.github.debajdutta.orderservice.common.exception.ResourceNotFoundException;
import io.github.debajdutta.orderservice.common.web.CurrentActorProvider;
import io.github.debajdutta.orderservice.order.domain.Region;
import io.github.debajdutta.orderservice.order.dto.OrderDtos.OrderResponse;
import io.github.debajdutta.orderservice.order.repository.OrderRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aopalliance.intercept.MethodInvocation;
import org.springframework.security.authorization.AuthorizationDeniedException;
import org.springframework.security.authorization.AuthorizationResult;
import org.springframework.security.authorization.method.MethodAuthorizationDeniedHandler;
import org.springframework.security.authorization.method.MethodInvocationResult;
import org.springframework.stereotype.Component;

/**
 * Decides how a denied access to a single order is answered: <b>404</b> when the order is outside the caller's
 * regions, <b>403</b> otherwise (in their regions, but e.g. not their own order).
 * <p>
 * Why 404: a 403 would confirm that the order exists, which lets someone enumerate other regions' orders by trying
 * ids (OWASP API1, Broken Object Level Authorization). "Not found" reveals nothing; the body is the same as for an id
 * that doesn't exist. Inside the caller's regions the order is visible anyway, so a 403 there gives nothing away.
 * <p>
 * Used with {@link org.springframework.security.authorization.method.HandleAuthorizationDenied @HandleAuthorizationDenied}
 * on {@code OrderService}: for {@link org.springframework.security.access.prepost.PostAuthorize @PostAuthorize} on reads (the returned order is checked) and {@link org.springframework.security.access.prepost.PreAuthorize @PreAuthorize}
 * on changes (the order's id is the first argument). Every out-of-scope attempt is logged as WARN: it is typical of
 * probing ids.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OrderAccessDeniedHandler implements MethodAuthorizationDeniedHandler {

    private final OrderRepository orders;
    private final DataScopeProvider dataScope;
    private final CurrentActorProvider actor;

    /** {@link org.springframework.security.access.prepost.PreAuthorize @PreAuthorize} denied (changes): look at the order the first argument names. */
    @Override
    public Object handleDeniedInvocation(MethodInvocation invocation, AuthorizationResult result) {
        Long id = (Long) invocation.getArguments()[0];
        Region region = orders.findById(id).map(o -> o.getRegion()).orElse(null);
        throw deny(invocation.getMethod().getName(), id, region, result);
    }

    /** {@link org.springframework.security.access.prepost.PostAuthorize @PostAuthorize} denied (reads): the order is the method's result. */
    @Override
    public Object handleDeniedInvocationResult(MethodInvocationResult invocationResult, AuthorizationResult result) {
        OrderResponse order = (OrderResponse) invocationResult.getResult();
        throw deny(invocationResult.getMethodInvocation().getMethod().getName(), order.id(), order.region(), result);
    }

    private RuntimeException deny(String operation, Long id, Region region, AuthorizationResult result) {
        DataScope scope = dataScope.current();
        if (region == null || !scope.allows(region)) {
            log.warn("Out-of-scope access: user={} {} order {} (region {}, allowed {}) -> 404",
                    LogSafe.value(actor.currentActor()), operation, id, region, scope);
            return new ResourceNotFoundException("Order", id);
        }
        return new AuthorizationDeniedException("Access Denied", result);   // in scope, not allowed -> 403
    }
}
