package org.learn.dmgtakehome.tenant;

import org.learn.dmgtakehome.common.TenantStatus;
import org.learn.dmgtakehome.common.error.ApiException;
import org.learn.dmgtakehome.tenant.dto.TenantDtos.CreateTenantRequest;
import org.learn.dmgtakehome.tenant.dto.TenantDtos.TenantResponse;
import org.learn.dmgtakehome.tenant.dto.TenantDtos.UpdateTenantStatusRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class TenantService {

    private final TenantRepository tenantRepository;

    public TenantService(TenantRepository tenantRepository) {
        this.tenantRepository = tenantRepository;
    }

    @Transactional
    public TenantResponse create(CreateTenantRequest request) {
        if (tenantRepository.existsByName(request.name())) {
            throw ApiException.conflict("Tenant name already exists: " + request.name());
        }
        Tenant tenant = tenantRepository.save(Tenant.builder()
                .name(request.name())
                .status(TenantStatus.ACTIVE)
                .build());
        return TenantResponse.from(tenant);
    }

    @Transactional(readOnly = true)
    public List<TenantResponse> list() {
        return tenantRepository.findAll().stream().map(TenantResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public TenantResponse get(Long id) {
        return TenantResponse.from(require(id));
    }

    @Transactional
    public TenantResponse updateStatus(Long id, UpdateTenantStatusRequest request) {
        Tenant tenant = require(id);
        tenant.setStatus(request.status());
        return TenantResponse.from(tenantRepository.save(tenant));
    }

    public Tenant require(Long id) {
        return tenantRepository.findById(id)
                .orElseThrow(() -> ApiException.notFound("Tenant not found: " + id));
    }

    public void requireActive(Long id) {
        if (require(id).getStatus() != TenantStatus.ACTIVE) {
            throw ApiException.unprocessable("Tenant is not active: " + id);
        }
    }
}
