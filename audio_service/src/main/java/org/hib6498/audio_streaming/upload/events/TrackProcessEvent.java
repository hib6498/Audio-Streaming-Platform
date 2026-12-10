package org.hib6498.audio_streaming.upload.events;

/**
 * Job for the transcoding worker: read {@code s3Key}, write the result to {@code outputKey}.
 *
 * <p>This is a message contract, not an internal class: the Python worker reads it. The fields,
 * their meaning and the versioning rules are in {@code contracts/events/README.md}; a golden
 * example of the JSON is checked by tests on both sides.
 */
public record TrackProcessEvent(
    Long trackId, String s3Key, String outputKey, Integer schemaVersion) {
  public static final int SCHEMA_VERSION = 1;

  public static TrackProcessEvent of(Long trackId, String s3Key, String outputKey) {
    return new TrackProcessEvent(trackId, s3Key, outputKey, SCHEMA_VERSION);
  }
}
