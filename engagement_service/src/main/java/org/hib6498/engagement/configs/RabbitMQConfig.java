package org.hib6498.engagement.configs;

import java.util.ArrayList;
import java.util.List;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarable;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.ExchangeBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.support.converter.DefaultJacksonJavaTypeMapper;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

@Configuration
public class RabbitMQConfig {
  public static final String CATALOG_QUEUE = "engagement.catalog";
  public static final String USERS_QUEUE = "engagement.users";
  public static final String DEAD_LETTER_SUFFIX = ".dlq";

  // the exchanges belong to the publishers; declaring them here too lets either side start first
  private static final String CATALOG_EXCHANGE = "catalog.exchange";
  private static final String USER_EXCHANGE = "user.exchange";
  private static final String USER_ROUTING_KEY = "user.info";
  private static final String DEAD_LETTER_EXCHANGE = "dlx.exchange";
  private static final int DELIVERY_LIMIT = 5;

  @Bean
  public Declarables topology() {
    TopicExchange catalog = ExchangeBuilder.topicExchange(CATALOG_EXCHANGE).build();
    TopicExchange users = ExchangeBuilder.topicExchange(USER_EXCHANGE).build();
    DirectExchange deadLetters = ExchangeBuilder.directExchange(DEAD_LETTER_EXCHANGE).build();
    Queue catalogQueue = queue(CATALOG_QUEUE);
    Queue usersQueue = queue(USERS_QUEUE);

    List<Declarable> declarables = new ArrayList<>();
    declarables.addAll(List.of(catalog, users, deadLetters, catalogQueue, usersQueue));
    declarables.add(BindingBuilder.bind(catalogQueue).to(catalog).with("#"));
    declarables.add(BindingBuilder.bind(usersQueue).to(users).with(USER_ROUTING_KEY));
    for (String name : List.of(CATALOG_QUEUE, USERS_QUEUE)) {
      Queue dead = QueueBuilder.durable(name + DEAD_LETTER_SUFFIX).quorum().build();
      Binding binding = BindingBuilder.bind(dead).to(deadLetters).with(dead.getName());
      declarables.add(dead);
      declarables.add(binding);
    }
    return new Declarables(declarables);
  }

  @Bean
  public MessageConverter converter() {
    JacksonJsonMessageConverter converter =
        new JacksonJsonMessageConverter(
            JsonMapper.builder()
                .configureForJackson2()
                .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .build());
    DefaultJacksonJavaTypeMapper typeMapper = new DefaultJacksonJavaTypeMapper();
    // the listener's parameter decides the type; class names in headers are not part of a contract
    typeMapper.setTrustedPackages("org.hib6498.engagement.catalog");
    converter.setJavaTypeMapper(typeMapper);
    return converter;
  }

  private static Queue queue(String name) {
    return QueueBuilder.durable(name)
        .quorum()
        .deadLetterExchange(DEAD_LETTER_EXCHANGE)
        .deadLetterRoutingKey(name + DEAD_LETTER_SUFFIX)
        .deliveryLimit(DELIVERY_LIMIT)
        .build();
  }
}
