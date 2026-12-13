package org.hib6498.audio_streaming.exceptions;

/**
 * auth_service could not answer (it is down, too slow, or refused this service's own login). The
 * caller sees {@code 503 AUTH_UNAVAILABLE} and may try again; nothing was changed.
 */
public class AuthUnavailableException extends ApiException {
  public AuthUnavailableException(String message) {
    super(ErrorCode.AUTH_UNAVAILABLE, message);
  }

  public AuthUnavailableException(String message, Throwable cause) {
    super(ErrorCode.AUTH_UNAVAILABLE, message);
    initCause(cause);
  }
}
