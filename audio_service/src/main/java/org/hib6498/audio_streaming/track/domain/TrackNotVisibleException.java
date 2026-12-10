package org.hib6498.audio_streaming.track.domain;

import org.hib6498.audio_streaming.domain.DomainException;

/** The track does not exist, or exists but this caller may not know about it yet. Same answer. */
public class TrackNotVisibleException extends DomainException {
  public TrackNotVisibleException() {
    super("TRACK_NOT_FOUND", "The track was not found.");
  }
}
