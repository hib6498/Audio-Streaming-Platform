package org.hib6498.audio_streaming.outbox;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The relay's view of the outbox, as short transactions. A message is first <em>claimed</em>: its
 * next attempt is pushed a lease into the future, so no other instance takes it while this one
 * sends it, and a crash leaves it to be found again when the lease runs out. Sending happens
 * between the transactions, never inside one.
 */
@Service
public class OutboxQueue {
  private static final int MAX_ERROR_LENGTH = 1000;

  /** A claimed message, as the relay needs it. */
  public record Due(
      Long id,
      String exchange,
      String routingKey,
      String payload,
      int attempts,
      String correlationId) {}

  private final OutboxRepository repository;
  private final Clock clock;

  public OutboxQueue(OutboxRepository repository, Clock clock) {
    this.repository = repository;
    this.clock = clock;
  }

  @Transactional
  public List<Due> claim(int limit, Duration lease) {
    Timestamp now = Timestamp.from(clock.instant());
    Timestamp leaseEnds = Timestamp.from(clock.instant().plus(lease));
    return repository.lockDue(now, limit).stream()
        .map(
            row -> {
              row.setAttempts(row.getAttempts() + 1).setNextAttemptAt(leaseEnds);
              return new Due(
                  row.getId(),
                  row.getExchange(),
                  row.getRoutingKey(),
                  row.getPayload(),
                  row.getAttempts(),
                  row.getCorrelationId());
            })
        .toList();
  }

  @Transactional
  public void published(Long id) {
    repository
        .findById(id)
        .ifPresent(row -> row.setPublishedAt(Timestamp.from(clock.instant())).setLastError(null));
  }

  /** The send did not work: remember why, and try again after {@code retryIn}. */
  @Transactional
  public void failed(Long id, String error, Duration retryIn) {
    repository
        .findById(id)
        .ifPresent(
            row ->
                row.setLastError(truncated(error))
                    .setNextAttemptAt(Timestamp.from(clock.instant().plus(retryIn))));
  }

  /** Forgets messages that were sent long ago. */
  @Transactional
  public int purgePublishedOlderThan(Duration age) {
    return repository.deletePublishedBefore(Timestamp.from(clock.instant().minus(age)));
  }

  private static String truncated(String error) {
    if (error == null) return null;
    return error.length() <= MAX_ERROR_LENGTH ? error : error.substring(0, MAX_ERROR_LENGTH);
  }
}
