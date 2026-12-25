package org.hib6498.auth_microservice.outbox;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.sql.Timestamp;
import lombok.Data;
import lombok.experimental.Accessors;

/** One message waiting to be sent (or already sent). Never leaves the outbox module. */
@Data
@Accessors(chain = true)
@Entity
@Table(name = "outbox_message")
class OutboxMessageEntity {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(nullable = false, length = 100)
  private String exchange;

  @Column(name = "routing_key", nullable = false, length = 100)
  private String routingKey;

  @Column(nullable = false, length = 8000)
  private String payload;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Timestamp createdAt;

  @Column(name = "next_attempt_at", nullable = false)
  private Timestamp nextAttemptAt;

  @Column(nullable = false)
  private int attempts;

  @Column(name = "last_error", length = 1000)
  private String lastError;

  @Column(name = "published_at")
  private Timestamp publishedAt;

  /** The id of the request that caused this message; sent along as an AMQP property. */
  @Column(name = "correlation_id", length = 100)
  private String correlationId;
}
