package org.hib6498.audio_streaming.track.domain;

import org.hib6498.audio_streaming.domain.DomainException;

/** The track's lifecycle does not allow this step from where it is now. */
public class IllegalTrackTransitionException extends DomainException {
  public IllegalTrackTransitionException(Long trackId, TrackStatus from, String attempted) {
    super(
        "INVALID_TRACK_STATE",
        "Track " + trackId + " is " + from + " and cannot " + attempted + ".");
  }
}
