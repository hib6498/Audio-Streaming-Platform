package org.hib6498.auth_microservice.exceptions;

import java.util.List;
import lombok.Getter;
import org.hib6498.auth_microservice.exceptions.ApiExceptionHandler.FieldIssue;

/**
 * For rules that annotations cannot express, such as limits read from configuration. It renders
 * exactly like a Bean Validation failure: 422 with an "errors" list.
 */
@Getter
public class ValidationFailedException extends ApiException {
  private final List<FieldIssue> errors;

  public ValidationFailedException(List<FieldIssue> errors) {
    super(ErrorCode.VALIDATION_FAILED, ErrorCode.VALIDATION_FAILED.defaultDetail());
    this.errors = List.copyOf(errors);
  }
}
