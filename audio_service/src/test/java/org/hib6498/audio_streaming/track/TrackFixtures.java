package org.hib6498.audio_streaming.track;

import java.util.ArrayList;
import java.util.List;
import org.hib6498.audio_streaming.track.domain.TrackStatus;

/** Stored tracks for tests: a track row and its owner's artist row, as the database has them. */
final class TrackFixtures {
  static final long OWNER_ID = 7L;

  private TrackFixtures() {}

  static TrackEntity owned(long trackId, TrackStatus status) {
    TrackEntity track =
        new TrackEntity().setTrackId(trackId).setTitle("original").setTrackStatus(status);
    List<TrackUserEntity> features = new ArrayList<>();
    features.add(TrackUserEntity.of(track, OWNER_ID, TrackRole.OWNER));
    return track.setFeatures(features);
  }
}
