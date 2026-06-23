package org.learn.dmgtakehome.notification;

import jakarta.validation.Valid;
import org.learn.dmgtakehome.notification.dto.NotificationDtos.BatchResponse;
import org.learn.dmgtakehome.notification.dto.NotificationDtos.NotificationDetail;
import org.learn.dmgtakehome.notification.dto.NotificationDtos.NotificationView;
import org.learn.dmgtakehome.notification.dto.NotificationDtos.SubmitRequest;
import org.learn.dmgtakehome.security.CurrentUser;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/notifications")
@PreAuthorize("hasRole('TENANT_ADMIN')")
public class NotificationController {

    private final NotificationService service;

    public NotificationController(NotificationService service) {
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    public BatchResponse submit(@Valid @RequestBody SubmitRequest request,
                                @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        SubmitRequest effective = request.idempotencyKey() == null && idempotencyKey != null
                ? new SubmitRequest(request.channel(), request.recipients(), request.templateId(),
                request.subject(), request.rawBody(), request.variables(), request.scheduledAt(), idempotencyKey)
                : request;
        return service.submit(CurrentUser.ownTenantId(), effective);
    }

    @GetMapping("/{id}")
    public NotificationDetail get(@PathVariable Long id) {
        return service.getStatus(id);
    }

    @PostMapping("/{id}/cancel")
    public NotificationView cancel(@PathVariable Long id) {
        return service.cancel(id);
    }
}
