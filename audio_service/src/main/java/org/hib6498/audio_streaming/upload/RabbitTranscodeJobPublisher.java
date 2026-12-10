package org.hib6498.audio_streaming.upload;

import org.hib6498.audio_streaming.configs.RabbitMQConfig;
import org.hib6498.audio_streaming.upload.events.TrackProcessEvent;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

/** The RabbitMQ adapter of {@link TranscodeJobPublisher}. */
@Component
public class RabbitTranscodeJobPublisher implements TranscodeJobPublisher {
  private final RabbitTemplate rabbitTemplate;

  public RabbitTranscodeJobPublisher(RabbitTemplate rabbitTemplate) {
    this.rabbitTemplate = rabbitTemplate;
  }

  @Override
  public void publish(TrackProcessEvent job) {
    rabbitTemplate.convertAndSend(
        RabbitMQConfig.TRACK_EVENTS_EXCHANGE, RabbitMQConfig.TRACK_EVENTS_ROUTING_KEY, job);
  }
}
