package org.hib6498.audio_streaming.domain;

/**
 * A business rule was broken. Pure Java: it knows nothing about HTTP. {@code code} is the name of
 * one of the API contract's error codes; the exception handler turns it into the response, so the
 * mapping from rule to status lives in exactly one place.
 */
public class DomainException extends RuntimeException {
  private final String code;

  public DomainException(String code, String message) {
    super(message);
    this.code = code;
  }

  public String code() {
    return code;
  }
}
