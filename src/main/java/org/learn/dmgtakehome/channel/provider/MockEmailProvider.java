package org.learn.dmgtakehome.channel.provider;

import org.learn.dmgtakehome.common.Channel;
import org.springframework.stereotype.Component;

@Component
public class MockEmailProvider extends AbstractMockProvider {
    public MockEmailProvider(MockProviderProperties props) {
        super(Channel.EMAIL, props);
    }
}
