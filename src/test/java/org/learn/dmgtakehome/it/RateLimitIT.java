package org.learn.dmgtakehome.it;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

@TestPropertySource(properties = {
        "notification.rate-limit.default-rate-per-sec=2",
        "notification.rate-limit.default-burst=1",
        "notification.rate-limit.rate-limited-requeue-ms=100",
        "notification.mock.failure-rate=0",
        "notification.mock.permanent-failure-rate=0",
        "notification.mock.latency-ms=0",
        "notification.dispatch.poll-interval-ms=100"
})
class RateLimitIT extends AbstractIT {

    @Test
    void burstBeyondLimit_throttlesThenDrainsAllDelivered() throws Exception {
        String token = tenantToken();
        String resp = mockMvc.perform(post("/api/v1/notifications")
                        .header("Authorization", "Bearer " + token)
                        .header("Idempotency-Key", "rl-burst")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"channel\":\"EMAIL\"," +
                                "\"recipients\":[\"a@x.com\",\"b@x.com\",\"c@x.com\",\"d@x.com\",\"e@x.com\"]," +
                                "\"templateId\":1,\"variables\":{\"name\":\"Sam\",\"product\":\"Notif\"}}"))
                .andReturn().getResponse().getContentAsString();

        List<Long> ids = ids(resp);
        assertThat(ids).hasSize(5);

        // Eventually all drain to DELIVERED despite the tight rate limit.
        for (Long id : ids) {
            assertThat(pollState(id, token, 12000)).isEqualTo("DELIVERED");
        }

        // At least one unit must have been throttled (RATE_LIMITED) on the way.
        boolean anyRateLimited = ids.stream().anyMatch(id -> {
            try {
                return getJson("/api/v1/notifications/" + id, token).contains("\"toState\":\"RATE_LIMITED\"");
            } catch (Exception e) {
                return false;
            }
        });
        assertThat(anyRateLimited).isTrue();
    }

    private static List<Long> ids(String json) {
        List<Long> out = new ArrayList<>();
        Matcher m = Pattern.compile("\"id\":(\\d+)").matcher(json);
        while (m.find()) {
            out.add(Long.parseLong(m.group(1)));
        }
        return out;
    }
}
