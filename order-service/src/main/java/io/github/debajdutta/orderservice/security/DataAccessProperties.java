package io.github.debajdutta.orderservice.security;

import io.github.debajdutta.orderservice.order.domain.Region;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;
import java.util.Map;

/**
 * Data-level access settings ({@code app.data-access.*}).
 *
 * @param seedGrants region grants created at startup if missing (only with {@code app.seed-data=true}), by principal:
 *                   {@code app.data-access.seed-grants[paige]=US}. Only callers whose names are known in advance (our
 *                   auth-server's users and clients); Entra principals ({@code entra:<oid>}) are tenant-specific and
 *                   are granted by an admin at runtime.
 */
@ConfigurationProperties("app.data-access")
public record DataAccessProperties(Map<String, List<Region>> seedGrants) {

    public DataAccessProperties {
        seedGrants = seedGrants == null ? Map.of() : Map.copyOf(seedGrants);
    }
}
