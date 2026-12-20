package org.hib6498.audio_streaming.upload;

import lombok.extern.slf4j.Slf4j;
import org.hib6498.audio_streaming.exceptions.NotFoundException;
import org.hib6498.audio_streaming.track.TrackLifecycle;
import org.hib6498.audio_streaming.track.domain.IllegalTrackTransitionException;
import org.hib6498.audio_streaming.upload.events.TrackProcessingCompleteEvent;
import org.slf4j.MDC;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.support.AmqpHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Service;

@Slf4j
@Service
public class TrackProcessingCompleteEventConsumer {
  static final String SUCCESS = "SUCCESS";
  static final String FAILED = "FAILED";

  private final TrackLifecycle tracks;
  private final UploadReconciliation reconciliation;

  public TrackProcessingCompleteEventConsumer(
      TrackLifecycle tracks, UploadReconciliation reconciliation) {
    this.tracks = tracks;
    this.reconciliation = reconciliation;
  }

  /**
   * The id of the request that started the job comes back on the answer (an AMQP property, not part
   * of the message body); everything logged while the answer is handled carries it.
   */
  @RabbitListener(queues = "track.transcode.complete")
  public void onTranscodeResult(
      TrackProcessingCompleteEvent message,
      @Header(name = AmqpHeaders.CORRELATION_ID, required = false) String correlationId) {
    if (correlationId != null) MDC.put("correlationId", correlationId);
    try {
      onTranscodeResult(message);
    } finally {
      MDC.remove("correlationId");
    }
  }

  /** The answer itself. Taking it in is safe to repeat: see the track's lifecycle. */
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
        tracks.markReady(message.trackId(), message.s3Key());
        reconciliation.settle(message.trackId(), EncodingMetrics.SUCCEEDED);
      } else if (FAILED.equals(message.status())) {
        log.error("Transcode failed | trackId={} | error={}", message.trackId(), message.error());
        tracks.markFailed(message.trackId(), message.error());
        reconciliation.settle(message.trackId(), EncodingMetrics.FAILED);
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
