package org.hib6498.audio_streaming.upload;

import org.hib6498.audio_streaming.upload.events.TrackProcessEvent;

/**
 * Where a transcode job goes once an upload is complete. The upload use case only knows that a job
 * is handed over; that it travels over RabbitMQ to a Python worker is the adapter's business (and
 * lets the use case be tested with a plain mock). A failure to hand the job over throws, so the
 * caller's transaction rolls back and the client can try again.
 */
public interface TranscodeJobPublisher {
  void publish(TrackProcessEvent job);
}
