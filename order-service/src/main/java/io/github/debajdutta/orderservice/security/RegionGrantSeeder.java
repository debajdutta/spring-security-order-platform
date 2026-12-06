package io.github.debajdutta.orderservice.security;

import io.github.debajdutta.orderservice.order.domain.Region;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

/**
 * Creates the configured region grants at startup ({@code app.data-access.seed-grants}) if they don't exist yet,
 * then logs how many grants there are. Existing grants are never changed or removed, so grants an admin added at
 * runtime survive restarts. Off with {@code app.seed-data=false} (tests), like the sample orders.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@EnableConfigurationProperties(DataAccessProperties.class)
@ConditionalOnProperty(name = "app.seed-data", havingValue = "true", matchIfMissing = true)
public class RegionGrantSeeder implements ApplicationRunner {

    private final RegionGrantRepository grants;
    private final DataAccessProperties properties;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        int created = 0;
        for (Map.Entry<String, List<Region>> entry : properties.seedGrants().entrySet()) {
            for (Region region : entry.getValue()) {
                if (!grants.existsByPrincipalAndRegion(entry.getKey(), region)) {
                    grants.save(RegionGrant.of(entry.getKey(), region, "seed"));
                    created++;
                }
            }
        }
        log.info("Region grants: {} grants for {} principals (seeded {} new)",
                grants.count(), grants.countPrincipals(), created);
    }
}
