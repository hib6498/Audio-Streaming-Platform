package org.hib6498.audio_streaming.track.dtos;

/** Job for the transcoding worker: read {@code s3Key}, write the result to {@code outputKey}. */
public record TrackProcessEvent(Long trackId, String s3Key, String outputKey) {}
