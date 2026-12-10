package org.hib6498.audio_streaming.upload.domain;

/** What the API reports about an upload. EXPIRED is never stored: it follows from the clock. */
public enum UploadState {
  PENDING,
  COMPLETED,
  EXPIRED
}
