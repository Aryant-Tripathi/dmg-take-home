package org.learn.dmgtakehome.ratelimit;

import jakarta.validation.Valid;
import org.learn.dmgtakehome.ratelimit.RateLimitPolicyService.RateLimitDto;
import org.learn.dmgtakehome.security.CurrentUser;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/rate-limits")
@PreAuthorize("hasRole('TENANT_ADMIN')")
public class RateLimitController {

    private final RateLimitPolicyService service;

    public RateLimitController(RateLimitPolicyService service) {
        this.service = service;
    }

    @GetMapping
    public List<RateLimitDto> list() {
        return service.list(CurrentUser.ownTenantId());
    }

    @PutMapping
    public RateLimitDto put(@Valid @RequestBody RateLimitDto dto) {
        return service.upsert(CurrentUser.ownTenantId(), dto);
    }
}
