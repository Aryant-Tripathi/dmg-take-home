package org.learn.dmgtakehome.template;

import org.learn.dmgtakehome.common.Channel;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface TemplateRepository extends JpaRepository<Template, Long> {

    List<Template> findByTenantId(Long tenantId);

    Optional<Template> findByIdAndTenantId(Long id, Long tenantId);

    Optional<Template> findFirstByTenantIdAndNameAndChannelAndActiveTrue(
            Long tenantId, String name, Channel channel);

    Optional<Template> findTopByTenantIdAndNameAndChannelOrderByVersionDesc(
            Long tenantId, String name, Channel channel);

    List<Template> findByTenantIdAndChannel(Long tenantId, Channel channel);
}
