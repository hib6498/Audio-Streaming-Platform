package org.hib6498.audio_streaming.configs;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.hib6498.audio_streaming.configs.RabbitMQConfig.DELIVERY_LIMIT;
import static org.hib6498.audio_streaming.configs.RabbitMQConfig.TRACK_COMPLETE_QUEUE;
import static org.hib6498.audio_streaming.configs.RabbitMQConfig.TRACK_EVENTS_QUEUE;
import static org.hib6498.audio_streaming.configs.RabbitMQConfig.USER_QUEUE;
import static org.hib6498.audio_streaming.configs.RabbitMQConfig.deadLetterQueueName;

import com.rabbitmq.client.AMQP;
import com.rabbitmq.client.DefaultConsumer;
import com.rabbitmq.client.Envelope;
import com.rabbitmq.client.GetResponse;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageListener;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.listener.SimpleMessageListenerContainer;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.testcontainers.containers.RabbitMQContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Phase 1 / Step 4: proves the topology declared by RabbitMQConfig really dead-letters messages,
 * against a real RabbitMQ 4. It uses the production RabbitMQConfig beans, so it fails if the queue
 * arguments are wrong or rejected by the broker. Needs Docker.
 */
@Testcontainers
class RabbitDeadLetterTopologyTest {

  @Container static RabbitMQContainer rabbit = new RabbitMQContainer("rabbitmq:4-management");

  private static final List<String> PIPELINE_QUEUES =
      List.of(USER_QUEUE, TRACK_EVENTS_QUEUE, TRACK_COMPLETE_QUEUE);

  private static AnnotationConfigApplicationContext context;
  private static ConnectionFactory connectionFactory;
  private static RabbitAdmin admin;
  private static RabbitTemplate template;

  @Configuration
  static class BrokerConfig {
    @Bean
    ConnectionFactory connectionFactory() {
      return new CachingConnectionFactory(rabbit.getHost(), rabbit.getAmqpPort());
    }

    @Bean
    RabbitAdmin rabbitAdmin(ConnectionFactory connectionFactory) {
      return new RabbitAdmin(connectionFactory);
    }

    @Bean
    RabbitTemplate rabbitTemplate(ConnectionFactory connectionFactory) {
      return new RabbitTemplate(connectionFactory);
    }
  }

  @BeforeAll
  static void declareTopology() {
    context = new AnnotationConfigApplicationContext(RabbitMQConfig.class, BrokerConfig.class);
    connectionFactory = context.getBean(ConnectionFactory.class);
    admin = context.getBean(RabbitAdmin.class);
    template = context.getBean(RabbitTemplate.class);
    admin.initialize(); // declares every queue, exchange and binding, exactly as the app does
  }

  @AfterAll
  static void closeContext() {
    context.close();
  }

  @BeforeEach
  void emptyAllQueues() {
    for (String queue : PIPELINE_QUEUES) {
      admin.purgeQueue(queue, false);
      admin.purgeQueue(deadLetterQueueName(queue), false);
    }
  }

  @ParameterizedTest
  @ValueSource(strings = {USER_QUEUE, TRACK_EVENTS_QUEUE, TRACK_COMPLETE_QUEUE})
  void a_message_rejected_without_requeue_ends_up_in_the_dead_letter_queue(String queue) {
    template.send("", queue, message("payload")); // default exchange, like the worker does

    assertThat(awaitGetAndNack(queue, false)).as("a message to reject").isTrue();

    Message dead = template.receive(deadLetterQueueName(queue), 5_000);
    assertThat(dead).as("message in " + deadLetterQueueName(queue)).isNotNull();
    assertThat(new String(dead.getBody(), UTF_8)).isEqualTo("payload");
    assertThat(dead.getMessageProperties().getHeaders()).containsKey("x-death");
  }

  @Test
  void a_message_nobody_can_process_is_dead_lettered_after_the_delivery_limit() throws Exception {
    template.send("", TRACK_EVENTS_QUEUE, message("poison"));

    // A real consumer that fails every delivery and asks for a requeue. It must use basic.reject:
    // since RabbitMQ 4.3 a quorum queue counts a basic.reject(requeue=true) towards
    // x-delivery-limit, but NOT a basic.nack(requeue=true). x-delivery-count is recorded so a
    // failure explains itself.
    List<String> deliveryCounts = new CopyOnWriteArrayList<>();
    var channel = connectionFactory.createConnection().createChannel(false);
    Message dead;
    try {
      channel.basicConsume(
          TRACK_EVENTS_QUEUE,
          false,
          new DefaultConsumer(channel) {
            @Override
            public void handleDelivery(
                String consumerTag, Envelope envelope, AMQP.BasicProperties properties, byte[] body)
                throws IOException {
              deliveryCounts.add(
                  properties.getHeaders() == null
                      ? "none"
                      : String.valueOf(properties.getHeaders().get("x-delivery-count")));
              if (deliveryCounts.size() > DELIVERY_LIMIT + 5) {
                getChannel().basicAck(envelope.getDeliveryTag(), false); // runaway guard
                return;
              }
              getChannel().basicReject(envelope.getDeliveryTag(), true);
            }
          });

      dead = template.receive(deadLetterQueueName(TRACK_EVENTS_QUEUE), 15_000);
    } finally {
      channel.close();
    }

    assertThat(dead)
        .as("message dead-lettered; x-delivery-count seen on each delivery: %s", deliveryCounts)
        .isNotNull();
    assertThat(new String(dead.getBody(), UTF_8)).isEqualTo("poison");
    // First delivery plus DELIVERY_LIMIT redeliveries at most; the exact count may differ by one
    // between RabbitMQ versions, which is why this is an upper bound and not an equality.
    assertThat(deliveryCounts.size()).isBetween(1, DELIVERY_LIMIT + 1);
  }

  @Test
  void a_spring_listener_that_keeps_failing_is_dead_lettered_instead_of_looping() throws Exception {
    template.send("", TRACK_EVENTS_QUEUE, message("poison"));

    // The application's default setup: a listener container that requeues when the listener
    // throws. This checks the Spring AMQP version on the classpath against the RabbitMQ version
    // in the container: it only passes if Spring AMQP settles failed deliveries in a way the
    // broker counts towards x-delivery-limit.
    AtomicInteger invocations = new AtomicInteger();
    SimpleMessageListenerContainer container =
        new SimpleMessageListenerContainer(connectionFactory);
    container.setQueueNames(TRACK_EVENTS_QUEUE);
    container.setDefaultRequeueRejected(false);
    container.setMessageListener(
        (MessageListener)
            msg -> {
              if (invocations.incrementAndGet() > DELIVERY_LIMIT + 5) {
                throw new AmqpRejectAndDontRequeueException("runaway guard");
              }
              throw new IllegalStateException("handler keeps failing");
            });
    container.afterPropertiesSet();
    container.start();

    Message dead;
    try {
      dead = template.receive(deadLetterQueueName(TRACK_EVENTS_QUEUE), 15_000);
    } finally {
      container.stop();
    }

    assertThat(dead)
        .as("message dead-lettered after %s listener invocations", invocations.get())
        .isNotNull();
    assertThat(invocations.get())
        .as("listener invocations before the broker dead-lettered the message")
        .isBetween(1, DELIVERY_LIMIT + 1);
  }

  @Test
  void a_message_that_is_acknowledged_never_reaches_the_dead_letter_queue() {
    template.send("", TRACK_COMPLETE_QUEUE, message("fine"));

    boolean acked =
        awaitUntil(
            () ->
                Boolean.TRUE.equals(
                    template.execute(channel -> {
                      GetResponse response = channel.basicGet(TRACK_COMPLETE_QUEUE, false);
                      if (response == null) return false;
                      channel.basicAck(response.getEnvelope().getDeliveryTag(), false);
                      return true;
                    })),
            5_000);

    assertThat(acked).isTrue();
    assertThat(template.receive(deadLetterQueueName(TRACK_COMPLETE_QUEUE), 500)).isNull();
  }

  @Test
  void declaring_the_topology_again_is_harmless_like_an_application_restart() {
    assertThatCode(() -> admin.initialize()).doesNotThrowAnyException();
  }

  // ---------------------------------------------------------------- helpers

  private static Message message(String body) {
    return MessageBuilder.withBody(body.getBytes(UTF_8)).build();
  }

  private static boolean awaitGetAndNack(String queue, boolean requeue) {
    return awaitGetAndNack(queue, requeue, 5_000);
  }

  /** Fetch one message and reject it on the same channel, waiting for it to arrive. */
  private static boolean awaitGetAndNack(String queue, boolean requeue, long timeoutMillis) {
    return awaitUntil(
        () ->
            Boolean.TRUE.equals(
                template.execute(channel -> {
                  GetResponse response = channel.basicGet(queue, false);
                  if (response == null) return false;
                  channel.basicNack(response.getEnvelope().getDeliveryTag(), false, requeue);
                  return true;
                })),
        timeoutMillis);
  }

  private static boolean awaitUntil(java.util.function.BooleanSupplier condition, long millis) {
    long deadline = System.currentTimeMillis() + millis;
    while (System.currentTimeMillis() < deadline) {
      if (condition.getAsBoolean()) return true;
      try {
        Thread.sleep(50);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        return false;
      }
    }
    return false;
  }
}
