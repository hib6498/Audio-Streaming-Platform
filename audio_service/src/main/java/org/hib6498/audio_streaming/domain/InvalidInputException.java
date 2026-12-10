package org.hib6498.audio_streaming.domain;

import java.util.List;

/** The input breaks the rules. Carries every problem found, not just the first. */
public class InvalidInputException extends DomainException {
  private final List<Issue> issues;

  public InvalidInputException(List<Issue> issues) {
    super("VALIDATION_FAILED", "The request is not valid.");
    this.issues = List.copyOf(issues);
  }

  public List<Issue> issues() {
    return issues;
  }
}
