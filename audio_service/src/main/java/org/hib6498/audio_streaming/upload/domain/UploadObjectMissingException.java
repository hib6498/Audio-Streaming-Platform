package org.hib6498.audio_streaming.upload.domain;

import org.hib6498.audio_streaming.domain.DomainException;

/** The client said it was done, but the file is not in storage, or is not the declared size. */
public class UploadObjectMissingException extends DomainException {
  public UploadObjectMissingException() {
    super("UPLOAD_OBJECT_MISSING", "The uploaded file was not found in storage.");
  }
}
