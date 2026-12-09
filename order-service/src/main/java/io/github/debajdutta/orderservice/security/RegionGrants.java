package io.github.debajdutta.orderservice.security;

import io.github.debajdutta.orderservice.order.domain.Region;

import java.util.List;

/**
 * One caller's region grants, as the admin API shows them.
 *
 * @param principal the caller's identity as the API sees it: {@code paige}, {@code entra:<oid>}
 * @param regions   the regions they may see, in a fixed order (EU, US, APAC); empty = none
 */
public record RegionGrants(String principal, List<Region> regions) {
}
