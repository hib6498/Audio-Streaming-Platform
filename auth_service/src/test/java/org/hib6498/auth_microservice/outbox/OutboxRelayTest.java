package org.hib6498.auth_microservice.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.AmqpIOException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory.ConfirmType;
import org.springframework.amqp.rabbit.core.RabbitOperations;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.rabbitmq.autoconfigure.RabbitProperties;

@ExtendWith(MockitoExtension.class)
class OutboxRelayTest {

  @Mock OutboxQueue queue;
  @Mock RabbitTemplate rabbit;
  @Mock RabbitOperations operations;

  RabbitProperties properties = new RabbitProperties();
  OutboxRelay relay;

  @BeforeEach
  void setUp() {
    properties.setPublisherConfirmType(ConfirmType.SIMPLE);
    relay = new OutboxRelay(queue, rabbit, properties, 2, 30, 5000, 7);
  }

  /** Makes {@code rabbit.invoke(...)} run its callback against {@link #operations}. */
  private void rabbitRunsCallbacks() {
    doAnswer(
            call -> {
              RabbitOperations.OperationsCallback<?> callback = call.getArgument(0);
              return callback.doInRabbit(operations);
            })
        .when(rabbit)
        .invoke(any());
  }

  private static OutboxQueue.Due due(long id, int attempts) {
    return dueWith(id, attempts, null);
  }

  private static OutboxQueue.Due dueWith(long id, int attempts, String correlationId) {
    return new OutboxQueue.Due(
        id, "track.events", "track.process", "{\"trackId\":" + id + "}", attempts, correlationId);
  }

  @Test
  void a_message_is_marked_published_only_after_the_broker_confirmed_it() {
    rabbitRunsCallbacks();
    when(queue.claim(anyInt(), any())).thenReturn(List.of(due(1, 1)));

    relay.poll();

    InOrder inOrder = inOrder(operations, queue);
    ArgumentCaptor<Message> sent = ArgumentCaptor.forClass(Message.class);
    inOrder.verify(operations).send(eq("track.events"), eq("track.process"), sent.capture());
    inOrder.verify(operations).waitForConfirmsOrDie(5000);
    inOrder.verify(queue).published(1L);
    Message message = sent.getValue();
    assertThat(new String(message.getBody(), StandardCharsets.UTF_8)).isEqualTo("{\"trackId\":1}");
    assertThat(message.getMessageProperties().getContentType()).isEqualTo("application/json");
    assertThat(message.getMessageProperties().getDeliveryMode())
        .isEqualTo(MessageDeliveryMode.PERSISTENT);
    assertThat(message.getMessageProperties().getMessageId()).isEqualTo("outbox-1");
  }

  @Test
  void the_correlation_id_travels_as_an_amqp_property() {
    rabbitRunsCallbacks();
    when(queue.claim(anyInt(), any())).thenReturn(List.of(dueWith(1, 1, "req-123")));

    relay.poll();

    ArgumentCaptor<Message> sent = ArgumentCaptor.forClass(Message.class);
    verify(operations).send(anyString(), anyString(), sent.capture());
    assertThat(sent.getValue().getMessageProperties().getCorrelationId()).isEqualTo("req-123");
  }

  @Test
  void a_message_without_one_is_sent_without_one() {
    rabbitRunsCallbacks();
    when(queue.claim(anyInt(), any())).thenReturn(List.of(due(1, 1)));

    relay.poll();

    ArgumentCaptor<Message> sent = ArgumentCaptor.forClass(Message.class);
    verify(operations).send(anyString(), anyString(), sent.capture());
    assertThat(sent.getValue().getMessageProperties().getCorrelationId()).isNull();
  }

  @Test
  void a_message_the_broker_did_not_confirm_stays_unpublished_and_is_retried_later() {
    rabbitRunsCallbacks();
    // A second call finds nothing: a stub that always answers "a full batch" would never let the
    // relay's loop end.
    when(queue.claim(anyInt(), any()))
        .thenReturn(List.of(due(1, 1), due(2, 3)))
        .thenReturn(List.of());
    doThrow(new AmqpIOException(new java.io.IOException("connection reset")))
        .when(operations)
        .waitForConfirmsOrDie(anyLong());

    relay.poll();

    verify(queue, never()).published(any());
    verify(queue).failed(eq(1L), anyString(), eq(Duration.ofSeconds(30)));
    verify(queue).failed(eq(2L), anyString(), eq(Duration.ofSeconds(120)));
  }

  @Test
  void one_failing_message_does_not_stop_the_others() {
    rabbitRunsCallbacks();
    when(queue.claim(anyInt(), any()))
        .thenReturn(List.of(due(1, 1), due(2, 1)))
        .thenReturn(List.of());
    doThrow(new AmqpIOException(new java.io.IOException("nack")))
        .doNothing()
        .when(operations)
        .waitForConfirmsOrDie(anyLong());

    relay.poll();

    verify(queue).failed(eq(1L), anyString(), any());
    verify(queue).published(2L);
  }

  @Test
  void it_keeps_claiming_while_batches_come_back_full() {
    rabbitRunsCallbacks();
    when(queue.claim(anyInt(), any()))
        .thenReturn(List.of(due(1, 1), due(2, 1)))
        .thenReturn(List.of(due(3, 1)));

    relay.poll();

    verify(queue, times(2)).claim(eq(2), eq(Duration.ofSeconds(30)));
    verify(queue).published(3L);
  }

  @Test
  void one_poll_stops_after_a_fixed_number_of_batches_even_if_every_batch_is_full() {
    rabbitRunsCallbacks();
    when(queue.claim(anyInt(), any())).thenReturn(List.of(due(1, 1), due(2, 1)));

    relay.poll();

    verify(queue, times(20)).claim(eq(2), any());
  }

  @Test
  void nothing_due_means_nothing_sent() {
    when(queue.claim(anyInt(), any())).thenReturn(List.of());

    relay.poll();

    verify(rabbit, never()).invoke(any());
  }

  @Test
  void the_pause_between_retries_doubles_up_to_fifteen_minutes() {
    assertThat(OutboxRelay.retryPause(1)).isEqualTo(Duration.ofSeconds(30));
    assertThat(OutboxRelay.retryPause(2)).isEqualTo(Duration.ofSeconds(60));
    assertThat(OutboxRelay.retryPause(3)).isEqualTo(Duration.ofSeconds(120));
    assertThat(OutboxRelay.retryPause(7)).isEqualTo(Duration.ofMinutes(15));
    assertThat(OutboxRelay.retryPause(500)).isEqualTo(Duration.ofMinutes(15));
    assertThat(OutboxRelay.retryPause(0)).isEqualTo(Duration.ofSeconds(30));
  }

  @Test
  void the_relay_refuses_to_start_without_publisher_confirms() {
    RabbitProperties without = new RabbitProperties();
    OutboxRelay unconfirmed =
        new OutboxRelay(mock(OutboxQueue.class), rabbit, without, 50, 30, 5000, 7);

    assertThatThrownBy(unconfirmed::requireBrokerConfirms)
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("publisher-confirm-type=simple");
    relay.requireBrokerConfirms();
  }

  @Test
  void old_published_messages_are_purged() {
    when(queue.purgePublishedOlderThan(Duration.ofDays(7))).thenReturn(3);

    relay.purge();

    verify(queue).purgePublishedOlderThan(Duration.ofDays(7));
  }
}
