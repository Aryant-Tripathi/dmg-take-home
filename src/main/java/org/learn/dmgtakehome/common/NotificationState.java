package org.learn.dmgtakehome.common;

import java.util.Set;

/**
 * Delivery state machine states. See docs/03-LLD.md section 2 for the transition table.
 */
public enum NotificationState {
    PENDING,
    SCHEDULED,
    QUEUED,
    SENDING,
    SENT,
    DELIVERED,
    RATE_LIMITED,
    FAILED_TRANSIENT,
    FAILED_PERMANENT,
    CANCELLED;

    private static final Set<NotificationState> TERMINAL =
            Set.of(DELIVERED, FAILED_PERMANENT, CANCELLED);

    /** States from which the scheduler may pick a row for (re)dispatch when it is due. */
    private static final Set<NotificationState> READY =
            Set.of(QUEUED, SCHEDULED, RATE_LIMITED, FAILED_TRANSIENT);

    public boolean isTerminal() {
        return TERMINAL.contains(this);
    }

    public boolean isDispatchable() {
        return READY.contains(this);
    }
}
