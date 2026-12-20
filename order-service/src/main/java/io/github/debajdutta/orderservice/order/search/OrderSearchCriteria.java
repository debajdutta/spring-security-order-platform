package io.github.debajdutta.orderservice.order.search;

import io.github.debajdutta.orderservice.order.domain.OrderStatus;
import io.github.debajdutta.orderservice.order.domain.Region;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Set;
import java.util.StringJoiner;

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

    /**
     * A description that is safe to log: <b>which</b> filters were used, never the text the caller typed.
     * <p>
     * A record's default {@code toString()} prints every field, so logging the criteria would have written the
     * customer filter (part of a customer's name: personal data) and the item filter (free text, possibly with line
     * breaks that forge log lines) into the log. Overriding it here means any log statement that prints the criteria,
     * now or later, gets the safe form.
     * <pre>
     *   customer filter  "jane"      -&gt;  customer=&lt;given&gt;   (only that it was set; not the value, not its length)
     *   item filter      "mouse"     -&gt;  item=&lt;given&gt;       (free text: same rule)
     *   statuses, total range, dates, sort, paging, regions  -&gt;  logged as they are (not personal: our own values)
     * </pre>
     * Example: {@code OrderSearchCriteria[customer=<given>, statuses=[CREATED], sort=PLACED desc, offset=0,
     * limit=20, regions=[EU]]}. To see what was actually searched for while debugging, reproduce the request in
     * development (as penn or ada) or look at the order in the database by its id; see "Personal data never goes
     * into logs" in the order-service README.
     */
    @Override
    public String toString() {
        StringJoiner out = new StringJoiner(", ", "OrderSearchCriteria[", "]");
        if (customerContains != null) {
            out.add("customer=<given>");
        }
        if (productContains != null) {
            out.add("item=<given>");
        }
        if (statuses != null && !statuses.isEmpty()) {
            out.add("statuses=" + statuses);
        }
        if (minTotal != null || maxTotal != null) {
            out.add("total=" + orBlank(minTotal) + ".." + orBlank(maxTotal));
        }
        if (createdFromInclusive != null || createdToExclusive != null) {
            out.add("placed=" + orBlank(createdFromInclusive) + ".." + orBlank(createdToExclusive));
        }
        out.add("sort=" + sortField + (descending ? " desc" : " asc"));
        out.add("offset=" + offset);
        out.add("limit=" + limit);
        out.add("regions=" + (regions == null ? "all" : regions));
        return out.toString();
    }

    private static String orBlank(Object value) {
        return value == null ? "" : value.toString();
    }
}
