package org.learn.dmgtakehome.channel.provider;

import org.learn.dmgtakehome.common.Channel;
import org.springframework.stereotype.Component;

@Component
public class MockPushProvider extends AbstractMockProvider {
    public MockPushProvider(MockProviderProperties props) {
        super(Channel.PUSH, props);
    }
}
