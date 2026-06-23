package org.learn.dmgtakehome.report;

import org.learn.dmgtakehome.common.Channel;
import org.learn.dmgtakehome.common.NotificationState;
import org.learn.dmgtakehome.report.ReportDtos.DeliveryReport;
import org.learn.dmgtakehome.security.CurrentUser;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;

/**
 * Delivery reports. Tenant admins are scoped to their own tenant; platform admins may pass
 * an optional tenantId (omitted = platform-wide).
 */
@RestController
@RequestMapping("/api/v1/reports")
@PreAuthorize("hasAnyRole('TENANT_ADMIN','PLATFORM_ADMIN')")
public class ReportController {

    private final ReportService service;

    public ReportController(ReportService service) {
        this.service = service;
    }

    @GetMapping("/deliveries")
    public DeliveryReport deliveries(
            @RequestParam(required = false) Channel channel,
            @RequestParam(required = false) NotificationState state,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(required = false) Long tenantId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Long scope = CurrentUser.get().isPlatformAdmin() ? tenantId : CurrentUser.ownTenantId();
        return service.deliveries(scope, channel, state, from, to, page, Math.min(size, 200));
    }
}
