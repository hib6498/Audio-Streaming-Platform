package org.hib6498.auth_microservice.exceptions;

import lombok.Getter;

/** An error the caller can understand: it carries the contract's error code. */
@Getter
public class ApiException extends RuntimeException {
  private final ErrorCode code;

  public ApiException(ErrorCode code, String message) {
    super(message);
    this.code = code;
  }
}
