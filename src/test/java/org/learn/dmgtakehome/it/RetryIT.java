package org.learn.dmgtakehome.it;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

@TestPropertySource(properties = {
        "notification.mock.failure-rate=1.0",           // always transient failure
        "notification.mock.permanent-failure-rate=0",
        "notification.mock.latency-ms=0",
        "notification.retry.base-ms=10",
        "notification.retry.cap-ms=50",
        "notification.retry.jitter-ms=0",
        "notification.dispatch.poll-interval-ms=100"
})
class RetryIT extends AbstractIT {

    @Test
    void transientFailures_retryWithBackoff_thenExhaustToPermanent() throws Exception {
        String platform = platformToken();
        // Cap attempts at 2 so the retry path exhausts quickly and deterministically.
        mockMvc.perform(put("/api/v1/admin/global-limits")
                .header("Authorization", "Bearer " + platform)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"maxRatePerSecCeiling\":1000,\"maxBurstCeiling\":2000,\"maxRetryAttempts\":2}"));

        String token = tenantToken();
        String resp = mockMvc.perform(post("/api/v1/notifications")
                        .header("Authorization", "Bearer " + token)
                        .header("Idempotency-Key", "retry-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"channel\":\"EMAIL\",\"recipients\":[\"r@x.com\"],\"templateId\":1," +
                                "\"variables\":{\"name\":\"Sam\",\"product\":\"Notif\"}}"))
                .andReturn().getResponse().getContentAsString();
        long id = Long.parseLong(extract(resp, "id"));

        assertThat(pollState(id, token, 6000)).isEqualTo("FAILED_PERMANENT");

        String detail = getJson("/api/v1/notifications/" + id, token);
        assertThat(detail).contains("\"attemptCount\":2");
        assertThat(detail).contains("\"toState\":\"FAILED_TRANSIENT\"");   // retried at least once
        assertThat(detail).contains("\"toState\":\"FAILED_PERMANENT\"");   // then gave up
    }
}
