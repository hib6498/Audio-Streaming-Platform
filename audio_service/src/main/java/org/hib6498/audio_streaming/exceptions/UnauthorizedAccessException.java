package org.hib6498.audio_streaming.exceptions;

public class UnauthorizedAccessException extends ApiException {
  public UnauthorizedAccessException(String message) {
    super(ErrorCode.UNAUTHENTICATED, message);
  }
}
