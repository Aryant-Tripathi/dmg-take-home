package org.learn.dmgtakehome.config;

import org.learn.dmgtakehome.channel.ChannelConfig;
import org.learn.dmgtakehome.channel.ChannelConfigRepository;
import org.learn.dmgtakehome.common.Channel;
import org.learn.dmgtakehome.common.Role;
import org.learn.dmgtakehome.common.TenantStatus;
import org.learn.dmgtakehome.template.Template;
import org.learn.dmgtakehome.template.TemplateRepository;
import org.learn.dmgtakehome.tenant.GlobalLimit;
import org.learn.dmgtakehome.tenant.GlobalLimitRepository;
import org.learn.dmgtakehome.tenant.Tenant;
import org.learn.dmgtakehome.tenant.TenantRepository;
import org.learn.dmgtakehome.user.AppUser;
import org.learn.dmgtakehome.user.AppUserRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Seeds a platform admin, a demo tenant with a tenant admin, default global limits,
 * enabled channel configs, and a sample template. Idempotent: skips anything already present.
 */
@Component
@ConditionalOnProperty(name = "seed.enabled", havingValue = "true", matchIfMissing = true)
public class DataSeeder implements CommandLineRunner {

    private final TenantRepository tenantRepository;
    private final AppUserRepository userRepository;
    private final GlobalLimitRepository globalLimitRepository;
    private final ChannelConfigRepository channelConfigRepository;
    private final TemplateRepository templateRepository;
    private final PasswordEncoder passwordEncoder;

    @Value("${seed.platform-admin.username}") private String adminUsername;
    @Value("${seed.platform-admin.password}") private String adminPassword;
    @Value("${seed.demo-tenant.name}") private String demoTenantName;
    @Value("${seed.demo-tenant.tenant-admin-username}") private String tenantAdminUsername;
    @Value("${seed.demo-tenant.tenant-admin-password}") private String tenantAdminPassword;

    public DataSeeder(TenantRepository tenantRepository,
                      AppUserRepository userRepository,
                      GlobalLimitRepository globalLimitRepository,
                      ChannelConfigRepository channelConfigRepository,
                      TemplateRepository templateRepository,
                      PasswordEncoder passwordEncoder) {
        this.tenantRepository = tenantRepository;
        this.userRepository = userRepository;
        this.globalLimitRepository = globalLimitRepository;
        this.channelConfigRepository = channelConfigRepository;
        this.templateRepository = templateRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public void run(String... args) {
        seedGlobalLimit();
        seedPlatformAdmin();
        Tenant tenant = seedDemoTenant();
        seedTenantAdmin(tenant);
        seedChannelConfigs(tenant);
        seedSampleTemplate(tenant);
    }

    private void seedGlobalLimit() {
        if (globalLimitRepository.findTopByOrderByIdAsc().isEmpty()) {
            globalLimitRepository.save(GlobalLimit.builder()
                    .maxRatePerSecCeiling(1000)
                    .maxBurstCeiling(2000)
                    .maxRetryAttempts(5)
                    .build());
        }
    }

    private void seedPlatformAdmin() {
        if (!userRepository.existsByUsername(adminUsername)) {
            userRepository.save(AppUser.builder()
                    .username(adminUsername)
                    .passwordHash(passwordEncoder.encode(adminPassword))
                    .role(Role.PLATFORM_ADMIN)
                    .enabled(true)
                    .build());
        }
    }

    private Tenant seedDemoTenant() {
        return tenantRepository.findByName(demoTenantName)
                .orElseGet(() -> tenantRepository.save(Tenant.builder()
                        .name(demoTenantName)
                        .status(TenantStatus.ACTIVE)
                        .build()));
    }

    private void seedTenantAdmin(Tenant tenant) {
        if (!userRepository.existsByUsername(tenantAdminUsername)) {
            userRepository.save(AppUser.builder()
                    .username(tenantAdminUsername)
                    .passwordHash(passwordEncoder.encode(tenantAdminPassword))
                    .role(Role.TENANT_ADMIN)
                    .tenantId(tenant.getId())
                    .enabled(true)
                    .build());
        }
    }

    private void seedChannelConfigs(Tenant tenant) {
        for (Channel channel : Channel.values()) {
            if (channelConfigRepository.findByTenantIdAndChannel(tenant.getId(), channel).isEmpty()) {
                channelConfigRepository.save(ChannelConfig.builder()
                        .tenantId(tenant.getId())
                        .channel(channel)
                        .enabled(true)
                        .settingsJson("{}")
                        .build());
            }
        }
    }

    private void seedSampleTemplate(Tenant tenant) {
        if (templateRepository.findTopByTenantIdAndNameAndChannelOrderByVersionDesc(
                tenant.getId(), "welcome", Channel.EMAIL).isEmpty()) {
            templateRepository.save(Template.builder()
                    .tenantId(tenant.getId())
                    .name("welcome")
                    .channel(Channel.EMAIL)
                    .version(1)
                    .subject("Welcome, {{name}}!")
                    .body("Hello {{name}}, welcome to {{product}}.")
                    .active(true)
                    .build());
        }
    }
}
