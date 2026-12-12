package org.hib6498.audio_streaming.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.hib6498.audio_streaming.outbox.OutboxWriter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The outbox against a real database and a real broker. Messages are addressed to a queue of the
 * test's own (through the default exchange), so they never mix with real jobs.
 *
 * <p>"The service died after the commit and before sending" is simulated by committing a message
 * that is not due yet: the relay, which asks for due messages only, does not see it, exactly as if
 * the process that wrote it were gone. Making it due is the restart.
 */
class OutboxIntegrationTest extends AbstractIntegrationTest {
  @Autowired OutboxWriter outbox;
  @Autowired TransactionTemplate transaction;
  @Autowired JdbcTemplate jdbc;
  @Autowired RabbitAdmin rabbitAdmin;

  private final List<String> queues = new ArrayList<>();

  /** Durable: RabbitMQ 4 no longer accepts transient queues that are not exclusive. */
  private String newQueue() {
    String name = "outbox-test-" + UUID.randomUUID();
    rabbitAdmin.declareQueue(new Queue(name, true, false, false));
    queues.add(name);
    return name;
  }

  @AfterEach
  void removeQueues() {
    queues.forEach(rabbitAdmin::deleteQueue);
  }

  private Long write(String queue, Map<String, Object> body) {
    return transaction.execute(
        status -> {
          outbox.enqueue("", queue, body);
          return jdbc.queryForObject("SELECT max(id) FROM outbox_message", Long.class);
        });
  }

  /** Committed, but not due for an hour: no relay can see it from the moment it exists. */
  private Long writeNotYetDue(String queue, Map<String, Object> body) {
    return transaction.execute(
        status -> {
          outbox.enqueue("", queue, body);
          Long id = jdbc.queryForObject("SELECT max(id) FROM outbox_message", Long.class);
          jdbc.update(
              "UPDATE outbox_message SET next_attempt_at = now() + interval '1 hour' WHERE id = ?", id);
          return id;
        });
  }

  private boolean published(Long id) {
    return jdbc.queryForObject(
            "SELECT published_at IS NOT NULL FROM outbox_message WHERE id = ?", Boolean.class, id);
  }

  @Test
  void a_committed_message_is_delivered_and_then_marked_published() {
    String queue = newQueue();

    Long id = write(queue, Map.of("hello", "world"));

    Message received = rabbit.receive(queue, 10_000);
    assertThat(received).as("the relay should have sent it").isNotNull();
    assertThat(new String(received.getBody(), StandardCharsets.UTF_8)).isEqualTo("{\"hello\":\"world\"}");
    assertThat(received.getMessageProperties().getContentType()).isEqualTo("application/json");
    assertThat(received.getMessageProperties().getMessageId()).isEqualTo("outbox-" + id);
    await().atMost(Duration.ofSeconds(10)).until(() -> published(id));
  }

  @Test
  void a_message_that_was_committed_but_never_sent_is_sent_after_a_restart() {
    String queue = newQueue();
    // The writer's process died right after the commit: committed, not sent, and nobody is going
    // to send it yet.
    Long id = writeNotYetDue(queue, Map.of("survives", "the crash"));

    assertThat(rabbit.receive(queue, 3_000)).as("nothing is sent while it is not due").isNull();
    assertThat(published(id)).isFalse();

    // The restart: the message is due, and a relay finds it.
    jdbc.update("UPDATE outbox_message SET next_attempt_at = now() WHERE id = ?", id);

    Message received = rabbit.receive(queue, 10_000);
    assertThat(received).as("the relay should find it and send it").isNotNull();
    assertThat(new String(received.getBody(), StandardCharsets.UTF_8))
        .isEqualTo("{\"survives\":\"the crash\"}");
    await().atMost(Duration.ofSeconds(10)).until(() -> published(id));
  }

  @Test
  void the_id_of_the_request_that_wrote_a_message_is_on_the_message_that_arrives() {
    String queue = newQueue();
    org.slf4j.MDC.put("correlationId", "req-outbox-1");
    try {
      write(queue, Map.of("traced", "yes"));
    } finally {
      org.slf4j.MDC.remove("correlationId");
    }

    Message received = rabbit.receive(queue, 10_000);

    assertThat(received).isNotNull();
    assertThat(received.getMessageProperties().getCorrelationId()).isEqualTo("req-outbox-1");
  }

  @Test
  void a_rolled_back_transaction_leaves_nothing_to_send() {
    String queue = newQueue();
    Long before = jdbc.queryForObject("SELECT count(*) FROM outbox_message", Long.class);

    assertThatThrownBy(
            () ->
                transaction.executeWithoutResult(
                    status -> {
                      outbox.enqueue("", queue, Map.of("never", "sent"));
                      throw new IllegalStateException("the change failed after the message was written");
                    }))
        .isInstanceOf(IllegalStateException.class);

    assertThat(jdbc.queryForObject("SELECT count(*) FROM outbox_message", Long.class)).isEqualTo(before);
    assertThat(rabbit.receive(queue, 3_000)).isNull();
  }

  @Test
  void a_message_cannot_be_written_outside_a_transaction() {
    assertThatThrownBy(() -> outbox.enqueue("", "any-queue", Map.of("a", "b")))
        .isInstanceOf(IllegalTransactionStateException.class);
  }

  @Test
  void a_message_that_cannot_be_sent_is_kept_with_its_error_and_tried_again_later() {
    // A message addressed to an exchange that does not exist: the broker closes the channel.
    Long id =
        transaction.execute(
            status -> {
              outbox.enqueue("no-such-exchange", "key", Map.of("a", "b"));
              return jdbc.queryForObject("SELECT max(id) FROM outbox_message", Long.class);
            });

    await()
        .atMost(Duration.ofSeconds(15))
        .until(
            () ->
                jdbc.queryForObject(
                        "SELECT attempts >= 1 AND last_error IS NOT NULL FROM outbox_message WHERE id = ?",
                        Boolean.class,
                        id));

    assertThat(published(id)).isFalse();
    assertThat(
            jdbc.queryForObject(
                "SELECT next_attempt_at > now() FROM outbox_message WHERE id = ?", Boolean.class, id))
        .as("it is not retried in a tight loop")
        .isTrue();
    // keep the table tidy for the other tests
    jdbc.update("DELETE FROM outbox_message WHERE id = ?", id);
  }
}
