package org.hib6498.audio_streaming.upload;

import java.time.Instant;
import org.hib6498.audio_streaming.store.UploadStatus;

/** What the API reports about an upload. */
public enum UploadState {
  PENDING,
  COMPLETED,
  EXPIRED;

  /** EXPIRED is never stored: it follows from the clock, so no job has to flip it. */
  static UploadState of(UploadStatus stored, Instant expiresAt, Instant now) {
    if (stored == UploadStatus.COMPLETED) return COMPLETED;
    return expiresAt.isAfter(now) ? PENDING : EXPIRED;
  }
}
