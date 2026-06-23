package org.learn.dmgtakehome.template;

import jakarta.validation.Valid;
import org.learn.dmgtakehome.common.Channel;
import org.learn.dmgtakehome.security.CurrentUser;
import org.learn.dmgtakehome.template.dto.TemplateDtos.CreateTemplateRequest;
import org.learn.dmgtakehome.template.dto.TemplateDtos.PreviewRequest;
import org.learn.dmgtakehome.template.dto.TemplateDtos.PreviewResponse;
import org.learn.dmgtakehome.template.dto.TemplateDtos.TemplateResponse;
import org.learn.dmgtakehome.template.dto.TemplateDtos.UpdateTemplateRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/templates")
@PreAuthorize("hasRole('TENANT_ADMIN')")
public class TemplateController {

    private final TemplateService service;

    public TemplateController(TemplateService service) {
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public TemplateResponse create(@Valid @RequestBody CreateTemplateRequest req) {
        return service.create(CurrentUser.ownTenantId(), req);
    }

    @GetMapping
    public List<TemplateResponse> list(@RequestParam(required = false) Channel channel) {
        return service.list(CurrentUser.ownTenantId(), channel);
    }

    @GetMapping("/{id}")
    public TemplateResponse get(@PathVariable Long id) {
        return service.get(CurrentUser.ownTenantId(), id);
    }

    @PutMapping("/{id}")
    public TemplateResponse update(@PathVariable Long id, @Valid @RequestBody UpdateTemplateRequest req) {
        return service.update(CurrentUser.ownTenantId(), id, req);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        service.deactivate(CurrentUser.ownTenantId(), id);
    }

    @PostMapping("/{id}/preview")
    public PreviewResponse preview(@PathVariable Long id, @RequestBody PreviewRequest req) {
        return service.preview(CurrentUser.ownTenantId(), id, req.variables());
    }
}
