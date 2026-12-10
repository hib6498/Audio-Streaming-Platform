package org.hib6498.audio_streaming.upload.domain;

import org.hib6498.audio_streaming.domain.DomainException;

/** The time to upload ran out before the client said it was done. */
public class UploadExpiredException extends DomainException {
  public UploadExpiredException() {
    super("UPLOAD_EXPIRED", "The upload has expired. Start a new upload.");
  }
}
