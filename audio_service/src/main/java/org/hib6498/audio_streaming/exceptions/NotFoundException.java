package org.hib6498.audio_streaming.exceptions;

import org.springframework.http.HttpStatus;

public class NotFoundException extends ApiException {
  public NotFoundException(String message) {
    super(ErrorCode.NOT_FOUND, message);
  }

  public NotFoundException(ErrorCode code, String message) {
    super(code, message);
    if (code.status() != HttpStatus.NOT_FOUND) {
      throw new IllegalArgumentException(code + " is not a 404 code");
    }
  }
}
