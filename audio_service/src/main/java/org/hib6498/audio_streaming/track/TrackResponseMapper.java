package org.hib6498.audio_streaming.track;

import org.hib6498.audio_streaming.track.domain.TrackStatus;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import org.hib6498.audio_streaming.api.ApiPaths;
import org.hib6498.audio_streaming.track.domain.Track;
import org.hib6498.audio_streaming.track.dtos.TrackResponse;
import org.hib6498.audio_streaming.user.UserRef;
import org.springframework.stereotype.Component;

@Component
public class TrackResponseMapper {
  static final int MAX_FAILURE_REASON_LENGTH = 500;

  private final ApiPaths paths;

  public TrackResponseMapper(ApiPaths paths) {
    this.paths = paths;
  }

  /**
   * {@code users} holds how to show every user in {@code features} (the caller of this method asks
   * the user module for them, once per page). {@code callerId} is null for an anonymous caller.
   */
  public TrackResponse toResponse(
      TrackEntity track,
      Collection<TrackUserEntity> features,
      Map<Long, UserRef> users,
      Long callerId) {
    Track domain = TrackDomainMapper.toDomain(track, features);

    List<UserRef> featured =
        domain.featuredArtistIds().stream().map(userId -> refOf(users, userId)).toList();

    return new TrackResponse(
        track.getTrackId(),
        track.getTitle(),
        track.getTrackStatus(),
        track.getCreatedAt().toInstant(),
        refOf(users, domain.ownerId()),
        featured,
        paths.trackArtwork(track.getTrackId()),
        domain.failureReasonFor(callerId).map(TrackResponseMapper::capped).orElse(null));
  }

  private static UserRef refOf(Map<Long, UserRef> users, Long userId) {
    UserRef ref = users.get(userId);
    if (ref == null) {
      throw new IllegalStateException("User " + userId + " is missing from the user replica");
    }
    return ref;
  }

  /** The reason is the worker's raw text: never show all of it. */
  private static String capped(String reason) {
    return reason.length() <= MAX_FAILURE_REASON_LENGTH
        ? reason
        : reason.substring(0, MAX_FAILURE_REASON_LENGTH);
  }
}
