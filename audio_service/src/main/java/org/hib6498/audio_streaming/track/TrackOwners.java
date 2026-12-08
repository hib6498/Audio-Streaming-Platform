package org.hib6498.audio_streaming.track;

import java.util.Collection;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/** The one place that reads "who owns this track" out of a track's artist rows. */
final class TrackOwners {
  private TrackOwners() {}

  static Optional<Long> ownerOf(Collection<TrackUserEntity> features) {
    return features.stream()
        .filter(feature -> feature.getRole() == TrackRole.OWNER)
        .map(TrackUserEntity::userId)
        .findFirst();
  }

  static boolean isOwner(Collection<TrackUserEntity> features, Long userId) {
    return userId != null
        && ownerOf(features).map(owner -> Objects.equals(owner, userId)).orElse(false);
  }

  static Set<Long> userIds(Collection<TrackUserEntity> features) {
    return features.stream().map(TrackUserEntity::userId).collect(Collectors.toSet());
  }
}
