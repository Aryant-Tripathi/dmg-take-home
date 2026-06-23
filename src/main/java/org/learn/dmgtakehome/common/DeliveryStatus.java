package org.learn.dmgtakehome.common;

/** Outcome classification returned by a ChannelProvider. */
public enum DeliveryStatus {
    OK,
    TRANSIENT_FAILURE,
    PERMANENT_FAILURE
}
