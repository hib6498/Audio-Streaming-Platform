package org.hib6498.audio_streaming.upload;

import org.hib6498.audio_streaming.track.domain.TrackStatus;

public record CompleteUploadResponse(Long trackId, TrackStatus status) {}
