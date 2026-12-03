package org.hib6498.audio_streaming.track;

import java.util.Collection;
import java.util.Objects;
import java.util.Optional;
import org.hib6498.audio_streaming.user.UserInfoEntity;

/** The one place that reads "who owns this track" out of a track's artist rows. */
final class TrackOwners {
  private TrackOwners() {}

  static Optional<UserInfoEntity> ownerOf(Collection<TrackUserEntity> features) {
    return features.stream()
        .filter(feature -> feature.getRole() == TrackRole.OWNER)
        .map(TrackUserEntity::getUserInfo)
        .findFirst();
  }

  static boolean isOwner(Collection<TrackUserEntity> features, Long userId) {
    return userId != null
        && ownerOf(features).map(owner -> Objects.equals(owner.getUserId(), userId)).orElse(false);
  }
}
