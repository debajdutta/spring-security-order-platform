package io.github.debajdutta.orderservice.order.service;

import io.github.debajdutta.orderservice.common.web.CurrentActorProvider;
import io.github.debajdutta.orderservice.order.domain.Order;
import io.github.debajdutta.orderservice.order.dto.OrderDtos.OrderResponse;
import io.github.debajdutta.orderservice.security.LogSafe;
import io.github.debajdutta.orderservice.security.MaskingPolicy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Orders to API responses, applying field-level access ({@link MaskingPolicy}): the customer's name is masked for
 * callers who may not see it. Field-level access with DTOs: the entity keeps the real value, only the response
 * differs. (Spring Security's alternative, {@link org.springframework.security.authorization.method.AuthorizeReturnObject @AuthorizeReturnObject} with {@link org.springframework.security.authorization.method.HandleAuthorizationDenied @HandleAuthorizationDenied} on
 * a getter, proxies the returned object; our responses are records, which can't be proxied.)
 * <p>
 * DEBUG says that masking happened, to which field, for whom (the token subject) and on how many orders, never the
 * value: {@code Masked [customerName] for paige on 3 order(s)}.
 */
@Slf4j
@Component
@RequiredArgsConstructor
class OrderResponseMapper {

    private final MaskingPolicy masking;
    private final CurrentActorProvider actor;

    OrderResponse toResponse(Order order) {
        logIfMasked(masked(order) ? 1 : 0);
        return map(order);
    }

    Page<OrderResponse> toResponses(Page<Order> orders) {
        logIfMasked((int) orders.stream().filter(this::masked).count());
        return orders.map(this::map);
    }

    /** A mutable list (it may be filtered afterwards by {@link org.springframework.security.access.prepost.PostFilter @PostFilter}). */
    List<OrderResponse> toResponses(List<Order> orders) {
        logIfMasked((int) orders.stream().filter(this::masked).count());
        List<OrderResponse> responses = new ArrayList<>(orders.size());
        orders.forEach(order -> responses.add(map(order)));
        return responses;
    }

    private OrderResponse map(Order o) {
        String customer = masked(o) ? MaskingPolicy.mask(o.getCustomerName()) : o.getCustomerName();
        return new OrderResponse(o.getId(), customer, o.getProduct(), o.getQuantity(), o.getUnitPrice(),
                o.getTotalAmount(), o.getStatus(), o.getRegion(), o.getVersion(), o.getCreatedBy(), o.getUpdatedBy(),
                o.getCreatedAt(), o.getUpdatedAt());
    }

    private boolean masked(Order order) {
        return masking.masksCustomerName(order.getRegion());
    }

    private void logIfMasked(int count) {
        if (count > 0 && log.isDebugEnabled()) {
            log.debug("Masked [customerName] for {} on {} order(s)", LogSafe.value(actor.currentActor()), count);
        }
    }
}
