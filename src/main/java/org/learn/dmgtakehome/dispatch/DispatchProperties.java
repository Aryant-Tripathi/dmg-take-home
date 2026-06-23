package org.learn.dmgtakehome.dispatch;

import org.learn.dmgtakehome.common.Channel;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Dispatch subsystem configuration: backend mode, poller cadence, per-channel pool sizing. */
@ConfigurationProperties(prefix = "notification")
public class DispatchProperties {

    private Dispatch dispatch = new Dispatch();
    private Pools pools = new Pools();
    private RateLimit rateLimit = new RateLimit();

    public Dispatch getDispatch() { return dispatch; }
    public void setDispatch(Dispatch dispatch) { this.dispatch = dispatch; }
    public Pools getPools() { return pools; }
    public void setPools(Pools pools) { this.pools = pools; }
    public RateLimit getRateLimit() { return rateLimit; }
    public void setRateLimit(RateLimit rateLimit) { this.rateLimit = rateLimit; }

    public PoolSpec poolFor(Channel channel) {
        return switch (channel) {
            case EMAIL -> pools.getEmail();
            case SMS -> pools.getSms();
            case PUSH -> pools.getPush();
            case IN_APP -> pools.getInApp();
        };
    }

    public static class Dispatch {
        private String mode = "inprocess";
        private long pollIntervalMs = 1000;
        private int batchSize = 200;

        public String getMode() { return mode; }
        public void setMode(String mode) { this.mode = mode; }
        public long getPollIntervalMs() { return pollIntervalMs; }
        public void setPollIntervalMs(long pollIntervalMs) { this.pollIntervalMs = pollIntervalMs; }
        public int getBatchSize() { return batchSize; }
        public void setBatchSize(int batchSize) { this.batchSize = batchSize; }
    }

    public static class Pools {
        private PoolSpec email = new PoolSpec(4, 8, 1000);
        private PoolSpec sms = new PoolSpec(4, 8, 1000);
        private PoolSpec push = new PoolSpec(4, 8, 1000);
        private PoolSpec inApp = new PoolSpec(2, 4, 1000);

        public PoolSpec getEmail() { return email; }
        public void setEmail(PoolSpec email) { this.email = email; }
        public PoolSpec getSms() { return sms; }
        public void setSms(PoolSpec sms) { this.sms = sms; }
        public PoolSpec getPush() { return push; }
        public void setPush(PoolSpec push) { this.push = push; }
        public PoolSpec getInApp() { return inApp; }
        public void setInApp(PoolSpec inApp) { this.inApp = inApp; }
    }

    public static class RateLimit {
        private long rateLimitedRequeueMs = 1000;

        public long getRateLimitedRequeueMs() { return rateLimitedRequeueMs; }
        public void setRateLimitedRequeueMs(long v) { this.rateLimitedRequeueMs = v; }
    }

    public static class PoolSpec {
        private int core;
        private int max;
        private int queueCapacity;

        public PoolSpec() { }

        public PoolSpec(int core, int max, int queueCapacity) {
            this.core = core;
            this.max = max;
            this.queueCapacity = queueCapacity;
        }

        public int getCore() { return core; }
        public void setCore(int core) { this.core = core; }
        public int getMax() { return max; }
        public void setMax(int max) { this.max = max; }
        public int getQueueCapacity() { return queueCapacity; }
        public void setQueueCapacity(int queueCapacity) { this.queueCapacity = queueCapacity; }
    }
}
