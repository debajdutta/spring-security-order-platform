package io.github.debajdutta.orderservice.order.search;

import io.github.debajdutta.orderservice.order.domain.OrderStatus;
import io.github.debajdutta.orderservice.order.domain.Region;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Set;

/**
 * Internal query model, expressed in DOMAIN terms (entity statuses, instants,
 * sort fields). The API's own vocabulary ("state=open", "placedFrom=2026-11-01",
 * "orderBy=total") is translated into this by OrderSearchRequestMapper.
 * A null filter means "don't filter on this".
 * {@code regions} is never taken from the request: OrderSearchService sets it from the caller's data scope
 * (null = all regions, an ADMIN; empty = none).
 */
record OrderSearchCriteria(
        String customerContains,
        String productContains,
        Set<OrderStatus> statuses,
        BigDecimal minTotal,
        BigDecimal maxTotal,
        Instant createdFromInclusive,
        Instant createdToExclusive,
        OrderSortField sortField,
        boolean descending,
        int offset,
        int limit,
        Set<Region> regions) {

    /** The same criteria, limited to the caller's regions (null = all). */
    OrderSearchCriteria withRegions(Set<Region> callerRegions) {
        return new OrderSearchCriteria(customerContains, productContains, statuses, minTotal, maxTotal,
                createdFromInclusive, createdToExclusive, sortField, descending, offset, limit, callerRegions);
    }
}
