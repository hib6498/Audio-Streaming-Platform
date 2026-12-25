package org.hib6498.auth_microservice.exceptions;

/** The avatar store could not be read or written. Answers 503: the caller may retry. */
public class StorageException extends RuntimeException {
  public StorageException(String message, Throwable cause) {
    super(message, cause);
  }
}
