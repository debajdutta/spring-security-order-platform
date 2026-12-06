package io.github.debajdutta.orderservice.security;

import io.github.debajdutta.orderservice.order.domain.Region;

import java.util.EnumSet;
import java.util.Set;
import java.util.TreeSet;

/**
 * Which orders the current caller may see: all of them ({@code unrestricted}, an ADMIN) or those of {@code regions}.
 * An empty, restricted scope means nothing (fail closed).
 *
 * @param unrestricted true for callers who see every region (ADMIN)
 * @param regions      the granted regions; ignored when unrestricted
 */
public record DataScope(boolean unrestricted, Set<Region> regions) {

    /** Every region (ADMIN). */
    public static final DataScope ALL = new DataScope(true, EnumSet.allOf(Region.class));
    /** No region at all: the caller sees no orders. */
    public static final DataScope NONE = new DataScope(false, Set.of());

    public DataScope {
        regions = regions == null || regions.isEmpty() ? Set.of() : Set.copyOf(EnumSet.copyOf(regions));
    }

    public static DataScope of(Set<Region> regions) {
        return new DataScope(false, regions);
    }

    /** May the caller see orders of this region? */
    public boolean allows(Region region) {
        return unrestricted || (region != null && regions.contains(region));
    }

    @Override
    public String toString() {
        return unrestricted ? "all regions" : "regions=" + new TreeSet<>(regions);   // enum order: EU, US, APAC
    }
}
