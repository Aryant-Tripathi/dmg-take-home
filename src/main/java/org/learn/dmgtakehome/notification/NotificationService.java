package org.learn.dmgtakehome.notification;

import org.learn.dmgtakehome.audit.AuditService;
import org.learn.dmgtakehome.channel.ChannelConfigService;
import org.learn.dmgtakehome.common.AuditEventType;
import org.learn.dmgtakehome.common.JsonUtil;
import org.learn.dmgtakehome.common.NotificationState;
import org.learn.dmgtakehome.common.error.ApiException;
import org.learn.dmgtakehome.notification.dto.NotificationDtos.AuditView;
import org.learn.dmgtakehome.notification.dto.NotificationDtos.BatchResponse;
import org.learn.dmgtakehome.notification.dto.NotificationDtos.NotificationDetail;
import org.learn.dmgtakehome.notification.dto.NotificationDtos.NotificationView;
import org.learn.dmgtakehome.notification.dto.NotificationDtos.SubmitRequest;
import org.learn.dmgtakehome.security.AuthPrincipal;
import org.learn.dmgtakehome.security.CurrentUser;
import org.learn.dmgtakehome.template.Template;
import org.learn.dmgtakehome.template.TemplateRenderer;
import org.learn.dmgtakehome.template.TemplateService;
import org.learn.dmgtakehome.tenant.GlobalLimitService;
import org.learn.dmgtakehome.tenant.TenantService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class NotificationService {

    private final NotificationRepository repository;
    private final StateMachine stateMachine;
    private final AuditService auditService;
    private final TenantService tenantService;
    private final ChannelConfigService channelConfigService;
    private final TemplateService templateService;
    private final TemplateRenderer renderer;
    private final GlobalLimitService globalLimitService;

    public NotificationService(NotificationRepository repository,
                               StateMachine stateMachine,
                               AuditService auditService,
                               TenantService tenantService,
                               ChannelConfigService channelConfigService,
                               TemplateService templateService,
                               TemplateRenderer renderer,
                               GlobalLimitService globalLimitService) {
        this.repository = repository;
        this.stateMachine = stateMachine;
        this.auditService = auditService;
        this.tenantService = tenantService;
        this.channelConfigService = channelConfigService;
        this.templateService = templateService;
        this.renderer = renderer;
        this.globalLimitService = globalLimitService;
    }

    @Transactional
    public BatchResponse submit(Long tenantId, SubmitRequest req) {
        String batchId = StringUtils.hasText(req.idempotencyKey()) ? req.idempotencyKey() : UUID.randomUUID().toString();

        // Idempotent replay: a prior submit with the same key returns the same batch.
        List<Notification> existing = repository.findByBatchId(batchId);
        if (!existing.isEmpty()) {
            return toBatch(batchId, existing);
        }

        tenantService.requireActive(tenantId);
        channelConfigService.requireEnabled(tenantId, req.channel());

        Map<String, String> variables = req.variables() == null ? Map.of() : req.variables();
        String subjectTemplate;
        String bodyTemplate;
        Long templateId = req.templateId();
        if (templateId != null) {
            Template template = templateService.requireActiveById(tenantId, templateId);
            if (template.getChannel() != req.channel()) {
                throw ApiException.unprocessable("Template channel does not match request channel");
            }
            subjectTemplate = template.getSubject();
            bodyTemplate = template.getBody();
        } else {
            if (!StringUtils.hasText(req.rawBody())) {
                throw ApiException.badRequest("Either templateId or rawBody must be provided");
            }
            subjectTemplate = req.subject();
            bodyTemplate = req.rawBody();
        }

        // Render eagerly so missing-variable errors surface as a 400 at submit time.
        String renderedSubject = renderer.render(subjectTemplate, variables);
        String renderedBody = renderer.render(bodyTemplate, variables);

        boolean scheduled = req.scheduledAt() != null && req.scheduledAt().isAfter(Instant.now());
        NotificationState target = scheduled ? NotificationState.SCHEDULED : NotificationState.QUEUED;
        Instant nextAttemptAt = scheduled ? req.scheduledAt() : Instant.now();
        int maxAttempts = Math.max(1, globalLimitService.current().getMaxRetryAttempts());
        String variablesJson = JsonUtil.toJson(variables);

        List<Notification> created = req.recipients().stream().distinct().map(recipient -> {
            Notification n = Notification.builder()
                    .tenantId(tenantId)
                    .channel(req.channel())
                    .recipient(recipient)
                    .templateId(templateId)
                    .variablesJson(variablesJson)
                    .renderedSubject(renderedSubject)
                    .renderedBody(renderedBody)
                    .state(NotificationState.PENDING)
                    .attemptCount(0)
                    .maxAttempts(maxAttempts)
                    .batchId(batchId)
                    .scheduledAt(scheduled ? req.scheduledAt() : null)
                    .nextAttemptAt(nextAttemptAt)
                    .idempotencyKey(batchId + "::" + recipient)
                    .build();
            n = repository.save(n);
            stateMachine.transition(n, target, AuditEventType.STATE_TRANSITION, "accepted");
            return repository.save(n);
        }).toList();

        return toBatch(batchId, created);
    }

    @Transactional(readOnly = true)
    public NotificationDetail getStatus(Long id) {
        Notification n = loadScoped(id);
        List<AuditView> history = auditService.history(n.getId()).stream().map(AuditView::from).toList();
        return new NotificationDetail(NotificationView.from(n), history);
    }

    @Transactional
    public NotificationView cancel(Long id) {
        Notification n = loadScoped(id);
        stateMachine.transition(n, NotificationState.CANCELLED, AuditEventType.CANCELLED, "cancelled by user");
        return NotificationView.from(repository.save(n));
    }

    private Notification loadScoped(Long id) {
        AuthPrincipal principal = CurrentUser.get();
        if (principal.isPlatformAdmin()) {
            return repository.findById(id)
                    .orElseThrow(() -> ApiException.notFound("Notification not found: " + id));
        }
        return repository.findByIdAndTenantId(id, principal.tenantId())
                .orElseThrow(() -> ApiException.notFound("Notification not found: " + id));
    }

    private BatchResponse toBatch(String batchId, List<Notification> rows) {
        return new BatchResponse(batchId, rows.stream().map(NotificationView::from).toList());
    }
}
