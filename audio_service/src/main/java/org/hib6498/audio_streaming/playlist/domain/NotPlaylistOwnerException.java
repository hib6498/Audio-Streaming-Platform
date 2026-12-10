package org.hib6498.audio_streaming.playlist.domain;

import org.hib6498.audio_streaming.domain.DomainException;

/** Playlists are public, so the caller can see the playlist but it is not theirs: 403. */
public class NotPlaylistOwnerException extends DomainException {
  public NotPlaylistOwnerException() {
    super("FORBIDDEN", "You do not own this playlist");
  }
}
