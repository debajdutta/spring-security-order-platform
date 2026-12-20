package io.github.debajdutta.orderservice.order.search;

import io.github.debajdutta.orderservice.security.DataScope;
import io.github.debajdutta.orderservice.security.DataScopeProvider;
import io.github.debajdutta.orderservice.security.MaskingPolicy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The whole flow in three explicit steps:
 *   request (API terms) --map--> criteria (domain terms) --query--> entities --map--> response (API terms)
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class OrderSearchService {

    private final OrderSearchRequestMapper requestMapper;
    private final OrderSearchQuery query;
    private final OrderSearchResponseMapper responseMapper;
    private final DataScopeProvider dataScope;
    private final MaskingPolicy masking;

    public OrderSearchResponse search(OrderSearchRequest request) {
        if (request.customer() != null || "customer".equalsIgnoreCase(request.orderBy())) {
            masking.checkMayQueryCustomer();   // filtering/sorting by a field the caller sees masked would reveal it
        }
        DataScope scope = dataScope.current();
        OrderSearchCriteria criteria = requestMapper.toCriteria(request)    // 1. take & map (400 if invalid)
                .withRegions(scope.unrestricted() ? null : scope.regions());  //    + the caller's regions, never from the request
        OrderSearchResult result = query.search(criteria);                  // 2. the slice's own query
        // DEBUG line, e.g. "Order search OrderSearchCriteria[customer=<given>, sort=PLACED desc, offset=0, limit=20,
        // regions=[EU]] -> 1 of 1 matches". The criteria print only WHICH filters were set, never the typed text
        // (see OrderSearchCriteria#toString): the customer filter is part of a customer's name. Who searched is in the
        // access log line of the same request (user=..., by token subject).
        log.debug("Order search {} -> {} of {} matches", criteria, result.orders().size(), result.totalMatches());
        return responseMapper.toResponse(result, criteria);                 // 3. map to response
    }
}
