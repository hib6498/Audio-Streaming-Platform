package org.hib6498.audio_streaming.upload;

import org.hib6498.audio_streaming.track.TrackService;
import lombok.extern.slf4j.Slf4j;
import org.hib6498.audio_streaming.exceptions.NotFoundException;
import org.hib6498.audio_streaming.track.domain.IllegalTrackTransitionException;
import org.hib6498.audio_streaming.upload.events.TrackProcessingCompleteEvent;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Service;

@Slf4j
@Service
public class TrackProcessingCompleteEventConsumer {
  static final String SUCCESS = "SUCCESS";
  static final String FAILED = "FAILED";

  private final TrackService trackService;

  public TrackProcessingCompleteEventConsumer(TrackService trackService) {
    this.trackService = trackService;
  }

  @RabbitListener(queues = "track.transcode.complete")
  public void onTranscodeResult(TrackProcessingCompleteEvent message) {
    if (message.trackId() == null) {
      throw reject("Transcode result without trackId: " + message);
    }
    Integer version = message.schemaVersion();
    if (version != null && version > TrackProcessingCompleteEvent.SCHEMA_VERSION) {
      // A newer worker speaking a format we do not know: guessing could mark a track READY wrongly.
      throw reject(
          "Transcode result with unsupported schemaVersion "
              + version
              + " for track "
              + message.trackId());
    }
    log.info(
        "Transcode result received | trackId={} | status={}", message.trackId(), message.status());

    try {
      if (SUCCESS.equals(message.status())) {
        if (message.s3Key() == null || message.s3Key().isBlank()) {
          throw reject("SUCCESS result without s3Key for track " + message.trackId());
        }
        trackService.markCompleteTrackUpload(message.trackId(), message.s3Key());
      } else if (FAILED.equals(message.status())) {
        log.error("Transcode failed | trackId={} | error={}", message.trackId(), message.error());
        trackService.markTrackFailed(message.trackId(), message.error());
      } else {
        throw reject("Unknown status '" + message.status() + "' for track " + message.trackId());
      }
    } catch (IllegalTrackTransitionException e) {
      // A result the track's lifecycle can never accept (say, a success for a track that was never
      // sent for encoding): redelivery cannot help.
      throw reject("Transcode result the track cannot accept: " + e.getMessage());
    } catch (NotFoundException e) {
      // Track deleted while encoding: nothing to update. Letting this escape would make
      // RabbitMQ redeliver the message forever.
      log.warn(
          "Ignoring transcode result for a track that no longer exists | trackId={}",
          message.trackId());
    }
  }

  /** A message that can never succeed: don't requeue it, or it will loop forever. */
  private static AmqpRejectAndDontRequeueException reject(String reason) {
    log.error("Rejecting transcode result: {}", reason);
    return new AmqpRejectAndDontRequeueException(reason);
  }
}
