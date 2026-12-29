package org.hib6498.audio_streaming.configs;

import java.util.ArrayList;
import java.util.List;
import org.springframework.amqp.core.*;
import org.springframework.amqp.support.converter.DefaultJacksonJavaTypeMapper;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

@Configuration
public class RabbitMQConfig {
  public static final String USER_QUEUE = "user";
  public static final String USER_EXCHANGE = "user.exchange";
  public static final String USER_ROUTING_KEY = "user.info";

  public static final String TRACK_EVENTS_QUEUE = "track.transcode";
  public static final String TRACK_EVENTS_EXCHANGE = "track.events.exchange";
  public static final String TRACK_EVENTS_ROUTING_KEY = "track.events.process";
  public static final String TRACK_COMPLETE_QUEUE = "track.transcode.complete";

  public static final String CATALOG_EXCHANGE = "catalog.exchange";

  public static final String DEAD_LETTER_EXCHANGE = "dlx.exchange";
  public static final String DEAD_LETTER_SUFFIX = ".dlq";
  public static final int DELIVERY_LIMIT = 5;

  // user queue
  @Bean
  public Queue profileUpdateQueue() {
    return quorumQueueWithDeadLetter(USER_QUEUE);
  }

  @Bean
  public TopicExchange userExchange() {
    return ExchangeBuilder.topicExchange(USER_EXCHANGE).build();
  }

  @Bean
  public Binding userBinding(Queue profileUpdateQueue, TopicExchange userExchange) {
    return BindingBuilder.bind(profileUpdateQueue).to(userExchange).with(USER_ROUTING_KEY);
  }

  // track events queue
  @Bean
  public Queue trackEventsQueue() {
    return quorumQueueWithDeadLetter(TRACK_EVENTS_QUEUE);
  }

  @Bean
  public TopicExchange trackEventsExchange() {
    return ExchangeBuilder.topicExchange(TRACK_EVENTS_EXCHANGE).build();
  }

  @Bean
  public Binding trackEventsBinding(Queue trackEventsQueue, TopicExchange trackEventsExchange) {
    return BindingBuilder.bind(trackEventsQueue)
        .to(trackEventsExchange)
        .with(TRACK_EVENTS_ROUTING_KEY);
  }

  @Bean
  public Queue trackCompleteQueue() {
    return quorumQueueWithDeadLetter(TRACK_COMPLETE_QUEUE);
  }

  // no queue here: each consumer of the catalog declares and binds its own
  @Bean
  public TopicExchange catalogExchange() {
    return ExchangeBuilder.topicExchange(CATALOG_EXCHANGE).build();
  }

  // both use json messages
  @Bean
  public MessageConverter converter() {
    JacksonJsonMessageConverter converter = new JacksonJsonMessageConverter(messageJsonMapper());
    DefaultJacksonJavaTypeMapper typeMapper = new DefaultJacksonJavaTypeMapper();
    // The type of an incoming message is the type its listener asks for (the default), never the
    // class name in the __TypeId__ header: other services (and the worker) do not know our classes.
    typeMapper.setTrustedPackages(
        "org.hib6498.audio_streaming.upload.events", "org.hib6498.audio_streaming.user");
    converter.setJavaTypeMapper(typeMapper);
    return converter;
  }

  // dead letter declarations
  public static String deadLetterQueueName(String queue) {
    return queue + DEAD_LETTER_SUFFIX;
  }

  private static Queue quorumQueueWithDeadLetter(String name) {
    return QueueBuilder.durable(name)
        .quorum()
        .deadLetterExchange(DEAD_LETTER_EXCHANGE)
        .deadLetterRoutingKey(deadLetterQueueName(name))
        .deliveryLimit(DELIVERY_LIMIT)
        .build();
  }

  @Bean
  public Declarables deadLetterTopology() {
    DirectExchange deadLetterExchange =
        ExchangeBuilder.directExchange(DEAD_LETTER_EXCHANGE).build();

    List<Declarable> declarables = new ArrayList<>();
    declarables.add(deadLetterExchange);
    for (String queue : List.of(USER_QUEUE, TRACK_EVENTS_QUEUE, TRACK_COMPLETE_QUEUE)) {
      Queue deadLetterQueue = QueueBuilder.durable(deadLetterQueueName(queue)).quorum().build();
      declarables.add(deadLetterQueue);
      declarables.add(
          BindingBuilder.bind(deadLetterQueue)
              .to(deadLetterExchange)
              .with(deadLetterQueueName(queue)));
    }
    return new Declarables(declarables);
  }

  /*
   * Jackson 2 behaviour is kept on purpose: the worker and messages already queued expect it, for
   * dates as much as for anything else.
   */
  private static JsonMapper messageJsonMapper() {
    return JsonMapper.builder()
        .configureForJackson2()
        .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
        .build();
  }
}
