package org.learn.dmgtakehome.template;

import org.learn.dmgtakehome.common.Channel;
import org.learn.dmgtakehome.common.error.ApiException;
import org.learn.dmgtakehome.template.dto.TemplateDtos.CreateTemplateRequest;
import org.learn.dmgtakehome.template.dto.TemplateDtos.PreviewResponse;
import org.learn.dmgtakehome.template.dto.TemplateDtos.TemplateResponse;
import org.learn.dmgtakehome.template.dto.TemplateDtos.UpdateTemplateRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

@Service
public class TemplateService {

    private final TemplateRepository repository;
    private final TemplateRenderer renderer;

    public TemplateService(TemplateRepository repository, TemplateRenderer renderer) {
        this.repository = repository;
        this.renderer = renderer;
    }

    @Transactional
    public TemplateResponse create(Long tenantId, CreateTemplateRequest req) {
        int nextVersion = repository
                .findTopByTenantIdAndNameAndChannelOrderByVersionDesc(tenantId, req.name(), req.channel())
                .map(t -> t.getVersion() + 1)
                .orElse(1);
        deactivateExisting(tenantId, req.name(), req.channel());
        Template template = repository.save(Template.builder()
                .tenantId(tenantId)
                .name(req.name())
                .channel(req.channel())
                .version(nextVersion)
                .subject(req.subject())
                .body(req.body())
                .active(true)
                .build());
        return TemplateResponse.from(template);
    }

    @Transactional
    public TemplateResponse update(Long tenantId, Long id, UpdateTemplateRequest req) {
        Template existing = require(tenantId, id);
        // A PUT creates a new active version, preserving history.
        int nextVersion = repository
                .findTopByTenantIdAndNameAndChannelOrderByVersionDesc(tenantId, existing.getName(), existing.getChannel())
                .map(t -> t.getVersion() + 1)
                .orElse(1);
        deactivateExisting(tenantId, existing.getName(), existing.getChannel());
        Template template = repository.save(Template.builder()
                .tenantId(tenantId)
                .name(existing.getName())
                .channel(existing.getChannel())
                .version(nextVersion)
                .subject(req.subject())
                .body(req.body())
                .active(true)
                .build());
        return TemplateResponse.from(template);
    }

    @Transactional(readOnly = true)
    public List<TemplateResponse> list(Long tenantId, Channel channel) {
        List<Template> templates = channel == null
                ? repository.findByTenantId(tenantId)
                : repository.findByTenantIdAndChannel(tenantId, channel);
        return templates.stream().map(TemplateResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public TemplateResponse get(Long tenantId, Long id) {
        return TemplateResponse.from(require(tenantId, id));
    }

    @Transactional
    public void deactivate(Long tenantId, Long id) {
        Template t = require(tenantId, id);
        t.setActive(false);
        repository.save(t);
    }

    @Transactional(readOnly = true)
    public PreviewResponse preview(Long tenantId, Long id, Map<String, String> variables) {
        Template t = require(tenantId, id);
        return new PreviewResponse(
                renderer.render(t.getSubject(), variables),
                renderer.render(t.getBody(), variables));
    }

    /** Returns the active template for (tenant, name, channel) used at dispatch time. */
    @Transactional(readOnly = true)
    public Template requireActiveById(Long tenantId, Long id) {
        return require(tenantId, id);
    }

    private void deactivateExisting(Long tenantId, String name, Channel channel) {
        repository.findFirstByTenantIdAndNameAndChannelAndActiveTrue(tenantId, name, channel)
                .ifPresent(t -> {
                    t.setActive(false);
                    repository.save(t);
                });
    }

    private Template require(Long tenantId, Long id) {
        return repository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> ApiException.notFound("Template not found: " + id));
    }
}
