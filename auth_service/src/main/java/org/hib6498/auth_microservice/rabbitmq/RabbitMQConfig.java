package org.hib6498.auth_microservice.rabbitmq;

import org.springframework.amqp.core.*;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

@Configuration
public class RabbitMQConfig {
  public static final String EXCHANGE = "user.exchange";
  public static final String ROUTING_KEY = "user.info";

  @Bean
  public TopicExchange exchange() {
    return ExchangeBuilder.topicExchange(EXCHANGE).build();
  }

  @Bean
  public MessageConverter converter() {
    return new JacksonJsonMessageConverter(messageJsonMapper());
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
