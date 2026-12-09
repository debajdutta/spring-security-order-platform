package io.github.debajdutta.orderservice.admin;

import io.github.debajdutta.orderservice.order.domain.Region;
import io.github.debajdutta.orderservice.security.RegionGrantService;
import io.github.debajdutta.orderservice.security.RegionGrants;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Admin API for region grants: {@code /api/v1/admin/region-grants}. ADMIN role and the {@code orders.write} scope
 * (URL rule in SecurityConfig), and ADMIN again in {@link RegionGrantService}.
 * <pre>
 *   GET    /api/v1/admin/region-grants               every caller with their regions
 *   GET    /api/v1/admin/region-grants/{principal}   one caller ([] if none)
 *   PUT    /api/v1/admin/region-grants/{principal}   {"regions": ["US", "EU"]}: replaces the set ([] removes all)
 *   DELETE /api/v1/admin/region-grants/{principal}   removes all (204)
 * </pre>
 * {@code {principal}} is the caller's identity exactly as the API sees it (the {@code user} in {@code GET /api/v1/me}):
 * {@code paige}, or {@code entra:<oid>} for Microsoft Entra ID users.
 */
@RestController
@RequestMapping("/api/{version}/admin/region-grants")
@RequiredArgsConstructor
public class RegionGrantAdminController {

    private final RegionGrantService service;

    @GetMapping(version = "1")
    public List<RegionGrants> list() {
        return service.list();
    }

    @GetMapping(path = "/{principal}", version = "1")
    public RegionGrants get(@PathVariable @Size(max = 150) String principal) {
        return service.get(principal);
    }

    @PutMapping(path = "/{principal}", version = "1")
    public RegionGrants replace(@PathVariable @Size(max = 150) String principal,
                                @Valid @RequestBody RegionGrantsRequest request) {
        return service.replace(principal, request.regions());
    }

    @DeleteMapping(path = "/{principal}", version = "1")
    public ResponseEntity<Void> remove(@PathVariable @Size(max = 150) String principal) {
        service.remove(principal);
        return ResponseEntity.noContent().build();
    }

    /** PUT body: the complete set of regions the caller may see; {@code []} removes all. */
    public record RegionGrantsRequest(@NotNull List<@NotNull Region> regions) {
    }
}
