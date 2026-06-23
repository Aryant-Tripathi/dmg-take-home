package org.learn.dmgtakehome.it;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

@TestPropertySource(properties = {
        "notification.mock.failure-rate=0",
        "notification.mock.permanent-failure-rate=1.0",   // always permanent failure
        "notification.mock.latency-ms=0",
        "notification.dispatch.poll-interval-ms=100"
})
class PermanentFailureIT extends AbstractIT {

    @Test
    void permanentFailure_isTerminal_withNoRetry() throws Exception {
        String token = tenantToken();
        String resp = mockMvc.perform(post("/api/v1/notifications")
                        .header("Authorization", "Bearer " + token)
                        .header("Idempotency-Key", "perm-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"channel\":\"SMS\",\"recipients\":[\"+1\"],\"rawBody\":\"hi\"}"))
                .andReturn().getResponse().getContentAsString();
        long id = Long.parseLong(extract(resp, "id"));

        assertThat(pollState(id, token, 5000)).isEqualTo("FAILED_PERMANENT");
        String detail = getJson("/api/v1/notifications/" + id, token);
        assertThat(detail).contains("\"attemptCount\":1");                 // no retry on permanent
        assertThat(detail).doesNotContain("\"toState\":\"FAILED_TRANSIENT\"");
    }
}
