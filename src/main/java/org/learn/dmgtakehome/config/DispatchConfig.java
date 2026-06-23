package org.learn.dmgtakehome.config;

import org.learn.dmgtakehome.channel.provider.MockProviderProperties;
import org.learn.dmgtakehome.dispatch.DispatchProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling
@EnableConfigurationProperties({DispatchProperties.class, MockProviderProperties.class})
public class DispatchConfig {
}
