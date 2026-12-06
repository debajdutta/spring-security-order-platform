package io.github.debajdutta.orderservice.security;

/**
 * The data scope of the caller of the current request ({@link DataScope}).
 * <p>
 * The seam between enforcing data-level access and where the entitlements come from. Today
 * {@link RegionGrantDataScopeProvider} reads them from order-service's own table; in a larger organisation they might
 * come from a central entitlement service (called with a cache, or replicated by events). Enforcement (queries,
 * method security) only depends on this interface.
 */
public interface DataScopeProvider {

    DataScope current();
}
