package org.hib6498.audio_streaming.upload;

import java.time.Instant;
import org.hib6498.audio_streaming.track.domain.TrackStatus;
import org.hib6498.audio_streaming.upload.domain.UploadState;

public record UploadStatusResponse(
    Long uploadId, Long trackId, UploadState status, TrackStatus trackStatus, Instant expiresAt) {}
