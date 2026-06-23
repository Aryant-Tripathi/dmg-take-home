package org.learn.dmgtakehome.tenant;

import jakarta.validation.Valid;
import org.learn.dmgtakehome.tenant.dto.TenantDtos.CreateTenantRequest;
import org.learn.dmgtakehome.tenant.dto.TenantDtos.TenantResponse;
import org.learn.dmgtakehome.tenant.dto.TenantDtos.UpdateTenantStatusRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/tenants")
@PreAuthorize("hasRole('PLATFORM_ADMIN')")
public class TenantController {

    private final TenantService tenantService;

    public TenantController(TenantService tenantService) {
        this.tenantService = tenantService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public TenantResponse create(@Valid @RequestBody CreateTenantRequest request) {
        return tenantService.create(request);
    }

    @GetMapping
    public List<TenantResponse> list() {
        return tenantService.list();
    }

    @GetMapping("/{id}")
    public TenantResponse get(@PathVariable Long id) {
        return tenantService.get(id);
    }

    @PatchMapping("/{id}")
    public TenantResponse updateStatus(@PathVariable Long id,
                                       @Valid @RequestBody UpdateTenantStatusRequest request) {
        return tenantService.updateStatus(id, request);
    }
}
