package org.hib6498.audio_streaming.exceptions;

import java.time.Duration;
import lombok.Getter;

/** The caller has made too many requests and must wait ({@code Retry-After} says how long). */
@Getter
public class TooManyRequestsException extends ApiException {
  private final Duration retryAfter;

  public TooManyRequestsException(Duration retryAfter) {
    super(ErrorCode.RATE_LIMITED, null);
    this.retryAfter = retryAfter;
  }
}
