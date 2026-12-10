package org.hib6498.audio_streaming.track.dtos;

import java.time.Instant;
import java.util.List;
import org.hib6498.audio_streaming.track.domain.TrackStatus;
import org.hib6498.audio_streaming.user.UserRef;

public record TrackResponse(
    Long trackId,
    String title,
    TrackStatus status,
    Instant createdAt,
    UserRef owner,
    List<UserRef> featuredArtists,
    String artworkUrl,
    String failureReason) {}
