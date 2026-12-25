package org.hib6498.auth_microservice.outbox;

import java.sql.Timestamp;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface OutboxRepository extends JpaRepository<OutboxMessageEntity, Long> {

  /**
   * The unpublished messages that are due, locked for this transaction. A second instance asking at
   * the same time skips the rows this one holds instead of waiting for them.
   */
  @Query(
      value =
          "SELECT * FROM outbox_message WHERE published_at IS NULL AND next_attempt_at <= :now"
              + " ORDER BY id LIMIT :limit FOR UPDATE SKIP LOCKED",
      nativeQuery = true)
  List<OutboxMessageEntity> lockDue(@Param("now") Timestamp now, @Param("limit") int limit);

  @Modifying
  @Query(
      "DELETE FROM OutboxMessageEntity m WHERE m.publishedAt IS NOT NULL AND m.publishedAt < :before")
  int deletePublishedBefore(@Param("before") Timestamp before);

  /** For the metrics: messages written and not yet confirmed by the broker. */
  @Query("SELECT count(m) FROM OutboxMessageEntity m WHERE m.publishedAt IS NULL")
  long countPending();

  /**
   * For the metrics: pending messages whose last send failed (the broker or the network is ill).
   */
  @Query(
      "SELECT count(m) FROM OutboxMessageEntity m WHERE m.publishedAt IS NULL AND m.lastError IS NOT NULL")
  long countFailing();

  /** For the metrics: when the oldest pending message was written, or null if none waits. */
  @Query("SELECT min(m.createdAt) FROM OutboxMessageEntity m WHERE m.publishedAt IS NULL")
  Timestamp oldestPendingCreatedAt();
}
