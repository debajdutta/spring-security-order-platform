package io.github.debajdutta.orderservice.security;

import io.github.debajdutta.orderservice.order.domain.Region;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Startup grants are created once; existing ones (including those added at runtime) are left alone. */
class RegionGrantSeederTest {

    private final RegionGrantRepository grants = mock(RegionGrantRepository.class);
    private final DataAccessProperties properties = new DataAccessProperties(Map.of(
            "paige", List.of(Region.US),
            "order-batch", List.of(Region.EU, Region.US, Region.APAC)));

    @Test
    void missingGrantsAreCreated() {
        new RegionGrantSeeder(grants, properties).run(null);

        ArgumentCaptor<RegionGrant> saved = ArgumentCaptor.forClass(RegionGrant.class);
        verify(grants, times(4)).save(saved.capture());
        assertThat(saved.getAllValues()).extracting(RegionGrant::getPrincipal, RegionGrant::getRegion, RegionGrant::getCreatedBy)
                .contains(org.assertj.core.groups.Tuple.tuple("paige", Region.US, "seed"));
    }

    @Test
    void existingGrantsAreNotCreatedAgain() {
        when(grants.existsByPrincipalAndRegion(any(), any())).thenReturn(true);

        new RegionGrantSeeder(grants, properties).run(null);

        verify(grants, never()).save(any());
    }

    @Test
    void onlyTheMissingOneIsAdded() {
        when(grants.existsByPrincipalAndRegion(any(), any())).thenReturn(true);
        when(grants.existsByPrincipalAndRegion(eq("order-batch"), eq(Region.APAC))).thenReturn(false);

        new RegionGrantSeeder(grants, properties).run(null);

        verify(grants, times(1)).save(any());
    }
}
