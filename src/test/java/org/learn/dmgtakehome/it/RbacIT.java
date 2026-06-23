package org.learn.dmgtakehome.it;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.learn.dmgtakehome.common.Role;
import org.learn.dmgtakehome.common.TenantStatus;
import org.learn.dmgtakehome.tenant.Tenant;
import org.learn.dmgtakehome.tenant.TenantRepository;
import org.learn.dmgtakehome.user.AppUser;
import org.learn.dmgtakehome.user.AppUserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class RbacIT extends AbstractIT {

    @Autowired TenantRepository tenantRepository;
    @Autowired AppUserRepository userRepository;
    @Autowired PasswordEncoder passwordEncoder;

    @BeforeEach
    void seedSecondTenant() {
        if (userRepository.findByUsername("beta-admin").isEmpty()) {
            Tenant beta = tenantRepository.save(Tenant.builder()
                    .name("beta").status(TenantStatus.ACTIVE).build());
            userRepository.save(AppUser.builder()
                    .username("beta-admin")
                    .passwordHash(passwordEncoder.encode("beta123"))
                    .role(Role.TENANT_ADMIN)
                    .tenantId(beta.getId())
                    .enabled(true)
                    .build());
        }
    }

    @Test
    void noToken_returns401() throws Exception {
        mockMvc.perform(get("/api/v1/notifications/1")).andExpect(status().isUnauthorized());
    }

    @Test
    void tenantAdmin_onPlatformRoute_returns403() throws Exception {
        mockMvc.perform(get("/api/v1/tenants").header("Authorization", "Bearer " + tenantToken()))
                .andExpect(status().isForbidden());
    }

    @Test
    void platformAdmin_canCreateTenant() throws Exception {
        mockMvc.perform(post("/api/v1/tenants")
                        .header("Authorization", "Bearer " + platformToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"gamma-" + System.nanoTime() + "\"}"))
                .andExpect(status().isCreated());
    }

    @Test
    void crossTenantNotificationAccess_returns404() throws Exception {
        String acme = tenantToken();
        String resp = mockMvc.perform(post("/api/v1/notifications")
                        .header("Authorization", "Bearer " + acme)
                        .header("Idempotency-Key", "rbac-cross")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"channel\":\"EMAIL\",\"recipients\":[\"x@x.com\"],\"templateId\":1," +
                                "\"variables\":{\"name\":\"Sam\",\"product\":\"Notif\"}}"))
                .andReturn().getResponse().getContentAsString();
        long id = Long.parseLong(extract(resp, "id"));

        // Tenant 'beta' must not see tenant 'acme' notifications.
        mockMvc.perform(get("/api/v1/notifications/" + id)
                        .header("Authorization", "Bearer " + login("beta-admin", "beta123")))
                .andExpect(status().isNotFound());
    }
}
