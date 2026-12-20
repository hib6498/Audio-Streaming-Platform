package org.hib6498.audio_streaming.upload;

import org.hib6498.audio_streaming.configs.RabbitMQConfig;
import org.hib6498.audio_streaming.outbox.OutboxWriter;
import org.hib6498.audio_streaming.upload.events.TrackProcessEvent;
import org.springframework.stereotype.Component;

/**
 * The adapter of {@link TranscodeJobPublisher}: the job is written to the outbox, in the
 * transaction that moves the track to ENCODING, and the outbox relay sends it to RabbitMQ once that
 * transaction has committed. The job therefore exists exactly when the track is ENCODING.
 */
@Component
public class OutboxTranscodeJobPublisher implements TranscodeJobPublisher {
  private final OutboxWriter outbox;

  public OutboxTranscodeJobPublisher(OutboxWriter outbox) {
    this.outbox = outbox;
  }

  @Override
  public void publish(TrackProcessEvent job) {
    outbox.enqueue(
        RabbitMQConfig.TRACK_EVENTS_EXCHANGE, RabbitMQConfig.TRACK_EVENTS_ROUTING_KEY, job);
  }
}
