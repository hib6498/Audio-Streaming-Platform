package org.hib6498.auth_microservice.exceptions;

import java.time.Duration;
import lombok.Getter;

/** The caller has made too many attempts and must wait ({@code Retry-After} says how long). */
@Getter
public class TooManyRequestsException extends ApiException {
  private final Duration retryAfter;

  public TooManyRequestsException(String message, Duration retryAfter) {
    super(ErrorCode.TOO_MANY_REQUESTS, message);
    this.retryAfter = retryAfter;
  }
}
