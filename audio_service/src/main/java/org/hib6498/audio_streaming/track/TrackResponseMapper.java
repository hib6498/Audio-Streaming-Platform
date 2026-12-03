package org.hib6498.audio_streaming.track;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import org.hib6498.audio_streaming.api.ApiPaths;
import org.hib6498.audio_streaming.track.dtos.TrackResponse;
import org.hib6498.audio_streaming.user.UserInfoEntity;
import org.hib6498.audio_streaming.user.UserRef;
import org.springframework.stereotype.Component;

@Component
public class TrackResponseMapper {
  static final int MAX_FAILURE_REASON_LENGTH = 500;

  private final ApiPaths paths;

  public TrackResponseMapper(ApiPaths paths) {
    this.paths = paths;
  }

  /** {@code callerId} is null for an anonymous caller. */
  public TrackResponse toResponse(
      TrackEntity track, Collection<TrackUserEntity> features, Long callerId) {
    UserInfoEntity owner =
        TrackOwners.ownerOf(features)
            .orElseThrow(
                () -> new IllegalStateException("Track " + track.getTrackId() + " has no owner"));

    List<UserRef> featured =
        features.stream()
            .filter(feature -> feature.getRole() != TrackRole.OWNER)
            .map(TrackUserEntity::getUserInfo)
            .sorted(Comparator.comparing(UserInfoEntity::getUserId))
            .map(this::userRef)
            .toList();

    return new TrackResponse(
        track.getTrackId(),
        track.getTitle(),
        track.getTrackStatus(),
        track.getCreatedAt().toInstant(),
        userRef(owner),
        featured,
        paths.trackArtwork(track.getTrackId()),
        failureReasonFor(track, TrackOwners.isOwner(features, callerId)));
  }

  /** The reason is the worker's raw text, so only its owner sees it, and never all of it. */
  private static String failureReasonFor(TrackEntity track, boolean callerIsOwner) {
    if (!callerIsOwner || track.getTrackStatus() != TrackStatus.FAILED) return null;
    String reason = track.getFailureReason();
    if (reason == null || reason.length() <= MAX_FAILURE_REASON_LENGTH) return reason;
    return reason.substring(0, MAX_FAILURE_REASON_LENGTH);
  }

  private UserRef userRef(UserInfoEntity user) {
    return new UserRef(user.getUserId(), user.getDisplayName(), paths.avatar(user.getUserId()));
  }
}
