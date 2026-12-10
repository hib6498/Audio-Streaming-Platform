package org.hib6498.audio_streaming.track;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.hib6498.audio_streaming.track.domain.Track;

/**
 * The one place that translates between the stored rows (a track and its artist rows) and the
 * domain's {@link Track}. Phase 5 separates the persistence model properly; until then this keeps
 * the rules out of the entities.
 */
final class TrackDomainMapper {
  private TrackDomainMapper() {}

  /** The track with the artist rows it already holds. */
  static Track toDomain(TrackEntity entity) {
    List<TrackUserEntity> features = entity.getFeatures();
    return toDomain(entity, features == null ? List.of() : features);
  }

  static Track toDomain(TrackEntity entity, Collection<TrackUserEntity> features) {
    Long ownerId =
        features.stream()
            .filter(feature -> feature.getRole() == TrackRole.OWNER)
            .map(TrackUserEntity::userId)
            .findFirst()
            .orElse(null);
    List<Long> featured =
        features.stream()
            .filter(feature -> feature.getRole() != TrackRole.OWNER)
            .map(TrackUserEntity::userId)
            .sorted(Comparator.naturalOrder())
            .toList();
    return Track.rehydrate(
        entity.getTrackId(),
        entity.getTitle(),
        entity.getTrackStatus(),
        entity.getStreamKey(),
        entity.getFailureReason(),
        ownerId,
        featured);
  }

  /** Copies what a rule may have changed back onto the stored row. */
  static void writeBack(Track track, TrackEntity entity) {
    entity.setTitle(track.title());
    entity.setTrackStatus(track.status());
    entity.setStreamKey(track.streamKey());
    entity.setFailureReason(track.failureReason());
  }

  /** Every user an artist row mentions, so the user module can be asked once. */
  static Set<Long> userIds(Collection<TrackUserEntity> features) {
    return features.stream().map(TrackUserEntity::userId).collect(Collectors.toSet());
  }
}
