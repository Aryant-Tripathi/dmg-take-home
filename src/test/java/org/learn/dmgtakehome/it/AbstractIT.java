package org.learn.dmgtakehome.it;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Base for full-stack integration tests: boots the app on H2 with the dispatch subsystem
 * running, and provides JWT login + small polling helpers.
 */
@SpringBootTest
@AutoConfigureMockMvc
abstract class AbstractIT {

    @Autowired
    protected MockMvc mockMvc;

    protected String login(String username, String password) throws Exception {
        String resp = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}"))
                .andReturn().getResponse().getContentAsString();
        return extract(resp, "token");
    }

    protected String platformToken() throws Exception {
        return login("admin", "admin123");
    }

    protected String tenantToken() throws Exception {
        return login("acme-admin", "acme123");
    }

    protected String getJson(String url, String token) throws Exception {
        return mockMvc.perform(get(url).header("Authorization", "Bearer " + token))
                .andReturn().getResponse().getContentAsString();
    }

    protected String stateOf(long id, String token) throws Exception {
        return extract(getJson("/api/v1/notifications/" + id, token), "state");
    }

    /** Polls a notification until it reaches a terminal-ish state or times out. */
    protected String pollState(long id, String token, long timeoutMs) throws Exception {
        long deadline = System.currentTimeMillis() + timeoutMs;
        String state = stateOf(id, token);
        while (System.currentTimeMillis() < deadline
                && !state.equals("DELIVERED") && !state.equals("FAILED_PERMANENT") && !state.equals("CANCELLED")) {
            Thread.sleep(100);
            state = stateOf(id, token);
        }
        return state;
    }

    protected static String extract(String json, String field) {
        Matcher m = Pattern.compile("\"" + field + "\":\"?([^\",}]+)\"?").matcher(json);
        if (!m.find()) {
            throw new IllegalStateException("field '" + field + "' not in: " + json);
        }
        return m.group(1);
    }
}
