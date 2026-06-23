package org.learn.dmgtakehome.channel.provider;

import org.learn.dmgtakehome.common.Channel;
import org.springframework.stereotype.Component;

@Component
public class MockSmsProvider extends AbstractMockProvider {
    public MockSmsProvider(MockProviderProperties props) {
        super(Channel.SMS, props);
    }
}
