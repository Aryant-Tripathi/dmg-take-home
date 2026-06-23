package org.learn.dmgtakehome.channel.provider;

import org.learn.dmgtakehome.common.DeliveryStatus;

public record DeliveryResult(DeliveryStatus status, String detail) {

    public static DeliveryResult ok() {
        return new DeliveryResult(DeliveryStatus.OK, "delivered");
    }

    public static DeliveryResult transient_(String detail) {
        return new DeliveryResult(DeliveryStatus.TRANSIENT_FAILURE, detail);
    }

    public static DeliveryResult permanent(String detail) {
        return new DeliveryResult(DeliveryStatus.PERMANENT_FAILURE, detail);
    }

    public boolean isOk() {
        return status == DeliveryStatus.OK;
    }

    public boolean isTransient() {
        return status == DeliveryStatus.TRANSIENT_FAILURE;
    }
}
