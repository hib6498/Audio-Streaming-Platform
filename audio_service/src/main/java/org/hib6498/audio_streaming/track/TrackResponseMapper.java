package org.hib6498.audio_streaming.track;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.hib6498.audio_streaming.api.ApiPaths;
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
    Long ownerId =
        TrackOwners.ownerOf(features)
            .orElseThrow(
                () -> new IllegalStateException("Track " + track.getTrackId() + " has no owner"));

    List<UserRef> featured =
        features.stream()
            .filter(feature -> feature.getRole() != TrackRole.OWNER)
            .map(TrackUserEntity::userId)
            .sorted(Comparator.naturalOrder())
            .map(userId -> refOf(users, userId))
            .toList();

    return new TrackResponse(
        track.getTrackId(),
        track.getTitle(),
        track.getTrackStatus(),
        track.getCreatedAt().toInstant(),
        refOf(users, ownerId),
        featured,
        paths.trackArtwork(track.getTrackId()),
        failureReasonFor(track, TrackOwners.isOwner(features, callerId)));
  }

  private static UserRef refOf(Map<Long, UserRef> users, Long userId) {
    UserRef ref = users.get(userId);
    if (ref == null) {
      throw new IllegalStateException("User " + userId + " is missing from the user replica");
    }
    return ref;
  }

  /** The reason is the worker's raw text, so only its owner sees it, and never all of it. */
  private static String failureReasonFor(TrackEntity track, boolean callerIsOwner) {
    if (!callerIsOwner || track.getTrackStatus() != TrackStatus.FAILED) return null;
    String reason = track.getFailureReason();
    if (reason == null || reason.length() <= MAX_FAILURE_REASON_LENGTH) return reason;
    return reason.substring(0, MAX_FAILURE_REASON_LENGTH);
  }
}
