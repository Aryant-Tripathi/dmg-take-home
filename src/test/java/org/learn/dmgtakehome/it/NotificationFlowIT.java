package org.learn.dmgtakehome.it;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@TestPropertySource(properties = {
        "notification.mock.failure-rate=0",
        "notification.mock.permanent-failure-rate=0",
        "notification.mock.latency-ms=0",
        "notification.dispatch.poll-interval-ms=150"
})
class NotificationFlowIT extends AbstractIT {

    private String submit(String token, String idemKey, String body) throws Exception {
        return mockMvc.perform(post("/api/v1/notifications")
                        .header("Authorization", "Bearer " + token)
                        .header("Idempotency-Key", idemKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isAccepted())
                .andReturn().getResponse().getContentAsString();
    }

    @Test
    void immediateSend_reachesDelivered_withSingleSentTransition() throws Exception {
        String token = tenantToken();
        String resp = submit(token, "flow-1",
                "{\"channel\":\"EMAIL\",\"recipients\":[\"a@x.com\"],\"templateId\":1," +
                        "\"variables\":{\"name\":\"Sam\",\"product\":\"Notif\"}}");
        long id = Long.parseLong(extract(resp, "id"));

        assertThat(pollState(id, token, 5000)).isEqualTo("DELIVERED");

        String detail = getJson("/api/v1/notifications/" + id, token);
        // Full audit trail present, and exactly one SENT transition (no duplicate delivery).
        assertThat(detail).contains("\"toState\":\"QUEUED\"");
        assertThat(countOccurrences(detail, "\"toState\":\"SENT\"")).isEqualTo(1);
        assertThat(detail).contains("\"toState\":\"DELIVERED\"");
    }

    @Test
    void duplicateIdempotencyKey_returnsSameBatch() throws Exception {
        String token = tenantToken();
        String body = "{\"channel\":\"EMAIL\",\"recipients\":[\"dup@x.com\"],\"templateId\":1," +
                "\"variables\":{\"name\":\"Sam\",\"product\":\"Notif\"}}";
        long first = Long.parseLong(extract(submit(token, "flow-dup", body), "id"));
        long second = Long.parseLong(extract(submit(token, "flow-dup", body), "id"));
        assertThat(second).isEqualTo(first);
    }

    @Test
    void scheduledSend_isNotDeliveredImmediately() throws Exception {
        String token = tenantToken();
        String resp = submit(token, "flow-sched",
                "{\"channel\":\"EMAIL\",\"recipients\":[\"s@x.com\"],\"templateId\":1," +
                        "\"variables\":{\"name\":\"Sam\",\"product\":\"Notif\"}," +
                        "\"scheduledAt\":\"2999-01-01T00:00:00Z\"}");
        long id = Long.parseLong(extract(resp, "id"));
        assertThat(stateOf(id, token)).isEqualTo("SCHEDULED");
        Thread.sleep(400);
        assertThat(stateOf(id, token)).isEqualTo("SCHEDULED");
    }

    @Test
    void missingTemplateVariable_returns400() throws Exception {
        String token = tenantToken();
        mockMvc.perform(post("/api/v1/notifications")
                        .header("Authorization", "Bearer " + token)
                        .header("Idempotency-Key", "flow-miss")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"channel\":\"EMAIL\",\"recipients\":[\"m@x.com\"],\"templateId\":1," +
                                "\"variables\":{\"name\":\"Sam\"}}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void emptyRecipients_returns400() throws Exception {
        String token = tenantToken();
        mockMvc.perform(post("/api/v1/notifications")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"channel\":\"EMAIL\",\"recipients\":[],\"templateId\":1}"))
                .andExpect(status().isBadRequest());
    }

    private static int countOccurrences(String haystack, String needle) {
        int count = 0, idx = 0;
        while ((idx = haystack.indexOf(needle, idx)) != -1) {
            count++;
            idx += needle.length();
        }
        return count;
    }
}
