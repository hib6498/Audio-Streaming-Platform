package org.hib6498.audio_streaming.upload;

import static org.mockito.Mockito.verify;

import org.hib6498.audio_streaming.outbox.OutboxWriter;
import org.hib6498.audio_streaming.upload.events.TrackProcessEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class OutboxTranscodeJobPublisherTest {
  @Mock OutboxWriter outbox;

  @Test
  void the_job_goes_to_the_outbox_addressed_to_the_transcoder() {
    TrackProcessEvent job = TrackProcessEvent.of(42L, "uploads/42/source", "tracks/42/audio.ogg");

    new OutboxTranscodeJobPublisher(outbox).publish(job);

    verify(outbox)
        .enqueue(
            org.hib6498.audio_streaming.configs.RabbitMQConfig.TRACK_EVENTS_EXCHANGE,
            org.hib6498.audio_streaming.configs.RabbitMQConfig.TRACK_EVENTS_ROUTING_KEY,
            job);
  }
}
