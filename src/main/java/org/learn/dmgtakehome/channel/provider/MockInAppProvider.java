package org.learn.dmgtakehome.channel.provider;

import org.learn.dmgtakehome.common.Channel;
import org.springframework.stereotype.Component;

@Component
public class MockInAppProvider extends AbstractMockProvider {
    public MockInAppProvider(MockProviderProperties props) {
        super(Channel.IN_APP, props);
    }
}
