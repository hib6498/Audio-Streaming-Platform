package org.hib6498.audio_streaming.track;

import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Service;

@Service
public class TrackUserService {
  private final TrackUserRepository trackUserRepository;

  public TrackUserService(TrackUserRepository trackUserRepository) {
    this.trackUserRepository = trackUserRepository;
  }

  public boolean isOwner(Long trackId, Long userId) {
    return trackUserRepository.existsByKey_TrackIdAndKey_UserIdAndRole(
        trackId, userId, TrackRole.OWNER);
  }

  /** The artist rows of a new track: {@code ownerId} becomes the OWNER, everyone else FEATURE. */
  public List<TrackUserEntity> saveFeaturesForTrack(
      TrackEntity track, List<Long> userIds, Long ownerId) {
    List<TrackUserEntity> features =
        userIds.stream()
            .map(userId ->
                TrackUserEntity.of(
                    track,
                    userId,
                    Objects.equals(userId, ownerId) ? TrackRole.OWNER : TrackRole.FEATURE))
            .toList();

    return trackUserRepository.saveAll(features);
  }
}
