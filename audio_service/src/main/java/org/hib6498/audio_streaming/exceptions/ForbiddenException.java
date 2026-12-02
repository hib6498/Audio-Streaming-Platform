package org.hib6498.audio_streaming.exceptions;

public class ForbiddenException extends ApiException {
  public ForbiddenException(String message) {
    super(ErrorCode.FORBIDDEN, message);
  }
}
