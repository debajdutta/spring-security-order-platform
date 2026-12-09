package io.github.debajdutta.orderservice.order.domain;

/**
 * Where an order belongs. Data-level access is per region: a caller sees only the orders of the regions granted to
 * them (see {@code security/RegionGrant}); an ADMIN sees all.
 */
public enum Region {
    EU,
    US,
    APAC
}
