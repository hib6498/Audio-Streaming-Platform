package org.hib6498.audio_streaming.track.domain;

import org.hib6498.audio_streaming.domain.DomainException;

/** The caller can see the track but is not its owner. */
public class NotTrackOwnerException extends DomainException {
  public NotTrackOwnerException() {
    super("FORBIDDEN", "You do not own this track");
  }
}
