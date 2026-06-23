package org.learn.dmgtakehome.tenant;

import jakarta.validation.Valid;
import org.learn.dmgtakehome.tenant.GlobalLimitService.GlobalLimitDto;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/global-limits")
@PreAuthorize("hasRole('PLATFORM_ADMIN')")
public class GlobalLimitController {

    private final GlobalLimitService service;

    public GlobalLimitController(GlobalLimitService service) {
        this.service = service;
    }

    @GetMapping
    public GlobalLimitDto get() {
        return service.get();
    }

    @PutMapping
    public GlobalLimitDto update(@Valid @RequestBody GlobalLimitDto dto) {
        return service.update(dto);
    }
}
