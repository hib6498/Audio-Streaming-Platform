package org.hib6498.audio_streaming.playlist;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import org.hib6498.audio_streaming.track.TrackDeleted;
import org.junit.jupiter.api.Test;

class PlaylistTrackCleanupTest {

  private final PlaylistTrackRepository repository = mock(PlaylistTrackRepository.class);
  private final PlaylistTrackCleanup cleanup = new PlaylistTrackCleanup(repository);

  @Test
  void a_deleted_track_leaves_every_playlist() {
    cleanup.onTrackDeleted(new TrackDeleted(10L));

    verify(repository).deleteAllOfTrack(10L);
  }
}
