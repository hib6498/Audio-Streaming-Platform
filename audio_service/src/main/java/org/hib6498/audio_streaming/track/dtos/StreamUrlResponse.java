package org.hib6498.audio_streaming.track.dtos;

import java.time.Instant;

public record StreamUrlResponse(String url, Instant expiresAt) {}
