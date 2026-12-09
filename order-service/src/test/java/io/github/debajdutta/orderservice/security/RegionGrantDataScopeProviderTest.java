package io.github.debajdutta.orderservice.security;

import io.github.debajdutta.orderservice.order.domain.Region;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Who may see which regions: ADMIN all, others their grants, nobody else anything (fail closed). */
class RegionGrantDataScopeProviderTest {

    private final RegionGrantRepository grants = mock(RegionGrantRepository.class);
    private final RegionGrantDataScopeProvider provider = new RegionGrantDataScopeProvider(grants);

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void adminSeesAllRegionsWithoutLookup() {
        signIn("ada", "ROLE_ADMIN");

        assertThat(provider.current()).isEqualTo(DataScope.ALL);
        verify(grants, never()).findByPrincipal(anyString());   // the coarse role short-circuits
    }

    @Test
    void readerSeesHerGrantedRegions() {
        signIn("paige", "ROLE_READER");
        when(grants.findByPrincipal("paige")).thenReturn(List.of(RegionGrant.of("paige", Region.US, "seed")));

        DataScope scope = provider.current();

        assertThat(scope.unrestricted()).isFalse();
        assertThat(scope.regions()).containsExactly(Region.US);
        assertThat(scope.allows(Region.US)).isTrue();
        assertThat(scope.allows(Region.EU)).isFalse();
    }

    @Test
    void entraIdentitiesAreLookedUpByTheirNamespacedName() {
        signIn("entra:8ae0c3ca", "ROLE_WRITER");
        when(grants.findByPrincipal("entra:8ae0c3ca")).thenReturn(List.of(
                RegionGrant.of("entra:8ae0c3ca", Region.EU, "ada"), RegionGrant.of("entra:8ae0c3ca", Region.APAC, "ada")));

        assertThat(provider.current().regions()).containsExactlyInAnyOrder(Region.EU, Region.APAC);
    }

    @Test
    void roleWithoutGrantsSeesNothing() {
        signIn("newbie", "ROLE_READER");
        when(grants.findByPrincipal("newbie")).thenReturn(List.of());

        assertThat(provider.current()).isEqualTo(DataScope.NONE);
        assertThat(DataScope.NONE.allows(Region.EU)).isFalse();
    }

    @Test
    void noCallerSeesNothing() {
        assertThat(provider.current()).isEqualTo(DataScope.NONE);

        SecurityContextHolder.getContext().setAuthentication(new AnonymousAuthenticationToken("key", "anonymous",
                AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS")));
        assertThat(provider.current()).isEqualTo(DataScope.NONE);
    }

    @Test
    void scopeOfRegionsIsComparedByContent() {
        assertThat(DataScope.of(Set.of(Region.US))).isEqualTo(DataScope.of(Set.of(Region.US)));
        assertThat(DataScope.ALL.allows(Region.APAC)).isTrue();
    }

    private static void signIn(String name, String... authorities) {
        TestingAuthenticationToken auth = new TestingAuthenticationToken(name, null, authorities);
        auth.setAuthenticated(true);
        SecurityContextHolder.getContext().setAuthentication(auth);
    }
}
