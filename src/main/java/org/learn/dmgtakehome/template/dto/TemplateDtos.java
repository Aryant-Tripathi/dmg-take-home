package org.learn.dmgtakehome.template.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.learn.dmgtakehome.common.Channel;
import org.learn.dmgtakehome.template.Template;

import java.time.Instant;
import java.util.Map;

public final class TemplateDtos {

    private TemplateDtos() {
    }

    public record CreateTemplateRequest(
            @NotBlank String name,
            @NotNull Channel channel,
            String subject,
            @NotBlank String body) {
    }

    public record UpdateTemplateRequest(
            String subject,
            @NotBlank String body) {
    }

    public record PreviewRequest(Map<String, String> variables) {
    }

    public record PreviewResponse(String renderedSubject, String renderedBody) {
    }

    public record TemplateResponse(
            Long id, Long tenantId, String name, Channel channel, int version,
            String subject, String body, boolean active, Instant createdAt) {

        public static TemplateResponse from(Template t) {
            return new TemplateResponse(t.getId(), t.getTenantId(), t.getName(), t.getChannel(),
                    t.getVersion(), t.getSubject(), t.getBody(), t.isActive(), t.getCreatedAt());
        }
    }
}
