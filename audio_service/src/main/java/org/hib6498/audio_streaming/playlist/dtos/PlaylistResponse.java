package org.hib6498.audio_streaming.playlist.dtos;

import java.time.Instant;
import org.hib6498.audio_streaming.user.UserRef;

/** The contract's Playlist type: metadata only, the tracks come from their own endpoint. */
public record PlaylistResponse(
    Long playlistId,
    String title,
    String description,
    UserRef owner,
    Instant createdAt,
    String artworkUrl) {}
