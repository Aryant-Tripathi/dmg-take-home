package org.learn.dmgtakehome.notification;

import org.junit.jupiter.api.Test;
import org.learn.dmgtakehome.audit.AuditService;
import org.learn.dmgtakehome.common.AuditEventType;
import org.learn.dmgtakehome.common.NotificationState;
import org.learn.dmgtakehome.common.error.ApiException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class StateMachineTest {

    private final AuditService auditService = mock(AuditService.class);
    private final StateMachine stateMachine = new StateMachine(auditService);

    private Notification at(NotificationState state) {
        Notification n = new Notification();
        n.setState(state);
        return n;
    }

    @Test
    void appliesLegalTransitionAndAudits() {
        Notification n = at(NotificationState.QUEUED);
        stateMachine.transition(n, NotificationState.SENDING, AuditEventType.ATTEMPT, "go");
        assertThat(n.getState()).isEqualTo(NotificationState.SENDING);
        verify(auditService).record(n, NotificationState.QUEUED, NotificationState.SENDING,
                AuditEventType.ATTEMPT, "go");
    }

    @Test
    void rejectsIllegalTransition() {
        Notification n = at(NotificationState.SENT);
        assertThatThrownBy(() -> stateMachine.transition(n, NotificationState.QUEUED,
                AuditEventType.STATE_TRANSITION, "x"))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("Illegal state transition");
        assertThat(n.getState()).isEqualTo(NotificationState.SENT);
    }

    @Test
    void cannotCancelOnceSending() {
        assertThat(stateMachine.canTransition(NotificationState.SENDING, NotificationState.CANCELLED)).isFalse();
    }

    @Test
    void deliveredIsTerminal() {
        assertThat(stateMachine.canTransition(NotificationState.DELIVERED, NotificationState.QUEUED)).isFalse();
        assertThat(NotificationState.DELIVERED.isTerminal()).isTrue();
    }

    @Test
    void sameStateIsNoOp() {
        Notification n = at(NotificationState.QUEUED);
        stateMachine.transition(n, NotificationState.QUEUED, AuditEventType.STATE_TRANSITION, "noop");
        assertThat(n.getState()).isEqualTo(NotificationState.QUEUED);
    }
}
