package org.hib6498.audio_streaming.upload;

import java.time.Instant;
import java.util.Map;

public record CreateUploadResponse(
    Long uploadId,
    Long trackId,
    String uploadUrl,
    String method,
    Map<String, String> headers,
    Instant expiresAt) {}
