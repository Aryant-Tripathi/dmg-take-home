package org.learn.dmgtakehome.notification;

import org.learn.dmgtakehome.common.Channel;
import org.learn.dmgtakehome.common.NotificationState;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface NotificationRepository extends JpaRepository<Notification, Long> {

    Optional<Notification> findByTenantIdAndIdempotencyKey(Long tenantId, String idempotencyKey);

    Optional<Notification> findByIdAndTenantId(Long id, Long tenantId);

    List<Notification> findByBatchId(String batchId);

    /** Rows the dispatcher may (re)process: dispatchable state with a due next-attempt time. */
    @Query("""
            select n from Notification n
            where n.state in :states and n.nextAttemptAt <= :now
            order by n.nextAttemptAt asc
            """)
    List<Notification> findReadyForDispatch(@Param("states") List<NotificationState> states,
                                            @Param("now") Instant now,
                                            Pageable pageable);

    /** Delivery report query. Null filters are ignored; null tenantId means platform-wide. */
    @Query("""
            select n from Notification n
            where (:tenantId is null or n.tenantId = :tenantId)
              and (:channel is null or n.channel = :channel)
              and (:state is null or n.state = :state)
              and (:from is null or n.createdAt >= :from)
              and (:to is null or n.createdAt <= :to)
            order by n.createdAt desc
            """)
    Page<Notification> report(@Param("tenantId") Long tenantId,
                              @Param("channel") Channel channel,
                              @Param("state") NotificationState state,
                              @Param("from") Instant from,
                              @Param("to") Instant to,
                              Pageable pageable);

    long countByTenantIdAndState(Long tenantId, NotificationState state);

    /**
     * Atomically claims a ready row to SENDING. Returns 1 if this caller won the claim, 0 if the
     * row was already taken or is no longer dispatchable. This single conditional UPDATE is the
     * no-duplicate-delivery guard — concurrent claimers cannot both succeed.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update Notification n
            set n.state = :sending, n.attemptCount = n.attemptCount + 1,
                n.version = n.version + 1, n.updatedAt = :now
            where n.id = :id and n.state in :states
            """)
    int claimToSending(@Param("id") Long id,
                       @Param("sending") NotificationState sending,
                       @Param("states") List<NotificationState> states,
                       @Param("now") Instant now);

    /** State-count summary honouring the same optional filters as {@link #report}. */
    @Query("""
            select n.state, count(n) from Notification n
            where (:tenantId is null or n.tenantId = :tenantId)
              and (:channel is null or n.channel = :channel)
              and (:from is null or n.createdAt >= :from)
              and (:to is null or n.createdAt <= :to)
            group by n.state
            """)
    List<Object[]> summarizeByState(@Param("tenantId") Long tenantId,
                                    @Param("channel") Channel channel,
                                    @Param("from") Instant from,
                                    @Param("to") Instant to);
}
