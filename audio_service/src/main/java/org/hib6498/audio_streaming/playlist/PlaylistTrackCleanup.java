package org.hib6498.audio_streaming.playlist;

import org.hib6498.audio_streaming.track.TrackDeleted;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** A deleted track leaves every playlist, inside the deleting transaction. */
@Component
public class PlaylistTrackCleanup {
  private final PlaylistTrackRepository playlistTrackRepository;

  public PlaylistTrackCleanup(PlaylistTrackRepository playlistTrackRepository) {
    this.playlistTrackRepository = playlistTrackRepository;
  }

  @EventListener
  public void onTrackDeleted(TrackDeleted event) {
    playlistTrackRepository.deleteAllOfTrack(event.trackId());
  }
}
