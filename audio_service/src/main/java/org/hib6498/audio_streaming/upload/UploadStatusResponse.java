package org.hib6498.audio_streaming.upload;

import org.hib6498.audio_streaming.upload.domain.UploadState;
import java.time.Instant;
import org.hib6498.audio_streaming.track.domain.TrackStatus;

public record UploadStatusResponse(
    Long uploadId, Long trackId, UploadState status, TrackStatus trackStatus, Instant expiresAt) {}
