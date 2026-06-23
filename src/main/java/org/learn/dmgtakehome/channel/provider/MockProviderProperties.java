package org.learn.dmgtakehome.channel.provider;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Simulated provider behaviour, configurable via notification.mock.* */
@ConfigurationProperties(prefix = "notification.mock")
public record MockProviderProperties(
        double failureRate,
        double permanentFailureRate,
        long latencyMs) {

    public MockProviderProperties {
        if (failureRate < 0) failureRate = 0;
        if (permanentFailureRate < 0) permanentFailureRate = 0;
        if (latencyMs < 0) latencyMs = 0;
    }
}
