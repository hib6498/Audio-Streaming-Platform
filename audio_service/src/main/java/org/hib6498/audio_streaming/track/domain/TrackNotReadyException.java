package org.hib6498.audio_streaming.track.domain;

import org.hib6498.audio_streaming.domain.DomainException;

/** Something that needs a playable track was tried on one that is not READY. */
public class TrackNotReadyException extends DomainException {
  public TrackNotReadyException() {
    super("TRACK_NOT_READY", "The track is not ready.");
  }
}
