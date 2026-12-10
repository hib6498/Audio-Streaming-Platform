package org.hib6498.audio_streaming.upload.events;

/**
 * The transcoding worker's answer to a {@link TrackProcessEvent}: {@code SUCCESS} with the key of
 * the result, or {@code FAILED} with an error text. {@code schemaVersion} may be missing (an
 * older worker): that means version 1. A version newer than {@link #SCHEMA_VERSION} is rejected,
 * not guessed at. See {@code contracts/events/README.md}.
 */
public record TrackProcessingCompleteEvent(
    Long trackId, String s3Key, String status, String error, Integer schemaVersion) {
  public static final int SCHEMA_VERSION = 1;
}
