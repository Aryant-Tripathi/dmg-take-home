package org.learn.dmgtakehome.channel;

import jakarta.validation.Valid;
import org.learn.dmgtakehome.channel.ChannelConfigService.ChannelConfigDto;
import org.learn.dmgtakehome.common.Channel;
import org.learn.dmgtakehome.security.CurrentUser;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/channels/{channel}/config")
@PreAuthorize("hasRole('TENANT_ADMIN')")
public class ChannelConfigController {

    private final ChannelConfigService service;

    public ChannelConfigController(ChannelConfigService service) {
        this.service = service;
    }

    @GetMapping
    public ChannelConfigDto get(@PathVariable Channel channel) {
        return service.get(CurrentUser.ownTenantId(), channel);
    }

    @PutMapping
    public ChannelConfigDto put(@PathVariable Channel channel,
                                @Valid @RequestBody ChannelConfigDto dto) {
        return service.upsert(CurrentUser.ownTenantId(), channel, dto);
    }
}
