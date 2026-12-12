package org.hib6498.audio_streaming.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;

import java.lang.reflect.Method;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.hib6498.audio_streaming.upload.events.TrackProcessEvent;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@ExtendWith(MockitoExtension.class)
class OutboxWriterTest {
  private static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");

  @Mock OutboxRepository repository;

  private OutboxWriter writer() {
    return new OutboxWriter(
        repository, new Jackson2JsonMessageConverter(), Clock.fixed(NOW, ZoneOffset.UTC));
  }

  @Test
  void a_message_is_stored_as_the_json_it_would_have_been_sent_as_and_is_due_at_once() {
    writer()
        .enqueue(
            "track.events",
            "track.process",
            TrackProcessEvent.of(42L, "uploads/42/source", "tracks/42/audio.ogg"));

    ArgumentCaptor<OutboxMessageEntity> stored = ArgumentCaptor.forClass(OutboxMessageEntity.class);
    verify(repository).save(stored.capture());
    OutboxMessageEntity row = stored.getValue();
    assertThat(row.getExchange()).isEqualTo("track.events");
    assertThat(row.getRoutingKey()).isEqualTo("track.process");
    assertThat(row.getPayload())
        .contains("\"trackId\":42")
        .contains("\"s3Key\":\"uploads/42/source\"")
        .contains("\"outputKey\":\"tracks/42/audio.ogg\"")
        .contains("\"schemaVersion\":1");
    assertThat(row.getCreatedAt().toInstant()).isEqualTo(NOW);
    assertThat(row.getNextAttemptAt().toInstant()).isEqualTo(NOW);
    assertThat(row.getAttempts()).isZero();
    assertThat(row.getPublishedAt()).isNull();
  }

  @Test
  void the_message_remembers_the_request_that_caused_it() {
    MDC.put("correlationId", "req-123");
    try {
      writer().enqueue("x", "y", java.util.Map.of("a", "b"));
    } finally {
      MDC.remove("correlationId");
    }

    ArgumentCaptor<OutboxMessageEntity> stored = ArgumentCaptor.forClass(OutboxMessageEntity.class);
    verify(repository).save(stored.capture());
    assertThat(stored.getValue().getCorrelationId()).isEqualTo("req-123");
  }

  @Test
  void a_message_written_outside_any_request_has_no_correlation_id() {
    writer().enqueue("x", "y", java.util.Map.of("a", "b"));

    ArgumentCaptor<OutboxMessageEntity> stored = ArgumentCaptor.forClass(OutboxMessageEntity.class);
    verify(repository).save(stored.capture());
    assertThat(stored.getValue().getCorrelationId()).isNull();
  }

  @Test
  void it_must_be_called_inside_a_transaction() throws NoSuchMethodException {
    Method enqueue =
        OutboxWriter.class.getMethod("enqueue", String.class, String.class, Object.class);

    Transactional transactional = enqueue.getAnnotation(Transactional.class);

    assertThat(transactional).isNotNull();
    assertThat(transactional.propagation())
        .as("a message written outside the caller's transaction could outlive a rollback")
        .isEqualTo(Propagation.MANDATORY);
  }
}
