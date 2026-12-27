package org.hib6498.auth_microservice.exceptions;

import com.auth0.jwt.exceptions.JWTVerificationException;
import com.auth0.jwt.exceptions.TokenExpiredException;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.TypeMismatchException;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * The single place where an exception becomes an HTTP response. Every response is RFC 9457
 * problem+json with a stable "code". A 5xx never reveals internals.
 */
@Slf4j
@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

  public record FieldIssue(String field, String message) {}

  @ExceptionHandler(ApiException.class)
  public ResponseEntity<Object> handleApi(ApiException ex, WebRequest request) {
    ErrorCode code = ex.getCode();
    boolean useDefault =
        code.status().is5xxServerError() || ex.getMessage() == null || ex.getMessage().isBlank();
    String detail = useDefault ? code.defaultDetail() : ex.getMessage();
    if (ex instanceof ValidationFailedException validation) {
      return problem(ex, code, detail, request, Map.of("errors", validation.getErrors()));
    }
    ResponseEntity<Object> response = problem(ex, code, detail, request);
    if (ex instanceof TooManyRequestsException tooMany) {
      HttpHeaders headers = new HttpHeaders();
      headers.putAll(response.getHeaders());
      headers.set(HttpHeaders.RETRY_AFTER, Long.toString(wholeSeconds(tooMany.getRetryAfter())));
      return new ResponseEntity<>(response.getBody(), headers, response.getStatusCode());
    }
    return response;
  }

  // rounded up: a caller told to wait 0 seconds would retry at once and be refused again
  private static long wholeSeconds(Duration wait) {
    return wait.plusSeconds(1).minusNanos(1).toSeconds();
  }

  @ExceptionHandler(StorageException.class)
  public ResponseEntity<Object> handleStorage(StorageException ex, WebRequest request) {
    log.error("Object storage failed for {}", request.getDescription(false), ex);
    return problem(ex, ErrorCode.STORAGE_UNAVAILABLE, null, request);
  }

  /** Also what a login with an unknown user becomes: the same answer as a wrong password. */
  @ExceptionHandler(BadCredentialsException.class)
  public ResponseEntity<Object> handleBadCredentials(
      BadCredentialsException ex, WebRequest request) {
    return problem(ex, ErrorCode.INVALID_CREDENTIALS, null, request);
  }

  @ExceptionHandler(TokenExpiredException.class)
  public ResponseEntity<Object> handleTokenExpired(TokenExpiredException ex, WebRequest request) {
    return problem(ex, ErrorCode.TOKEN_EXPIRED, null, request);
  }

  @ExceptionHandler(JWTVerificationException.class)
  public ResponseEntity<Object> handleTokenInvalid(
      JWTVerificationException ex, WebRequest request) {
    return problem(ex, ErrorCode.TOKEN_INVALID, null, request);
  }

  // ---------- Spring Security: never let these fall into the catch-all 500 ----------

  @ExceptionHandler(AccessDeniedException.class)
  public ResponseEntity<Object> handleAccessDenied(AccessDeniedException ex, WebRequest request) {
    return problem(ex, ErrorCode.FORBIDDEN, null, request);
  }

  @ExceptionHandler(AuthenticationException.class)
  public ResponseEntity<Object> handleAuthentication(
      AuthenticationException ex, WebRequest request) {
    return problem(ex, ErrorCode.UNAUTHENTICATED, null, request);
  }

  // ---------- anything else ----------

  @ExceptionHandler(Exception.class)
  public ResponseEntity<Object> handleUnexpected(Exception ex, WebRequest request) {
    if (ex instanceof MaxUploadSizeExceededException) {
      return problem(ex, ErrorCode.PAYLOAD_TOO_LARGE, null, request);
    }
    log.error("Unhandled exception for {}", request.getDescription(false), ex);
    return problem(ex, ErrorCode.INTERNAL_ERROR, null, request);
  }

  // ---------- Spring MVC's own errors ----------

  @Override
  protected ResponseEntity<Object> handleMethodArgumentNotValid(
      MethodArgumentNotValidException ex,
      HttpHeaders headers,
      HttpStatusCode status,
      WebRequest request) {
    List<FieldIssue> issues =
        ex.getBindingResult().getAllErrors().stream()
            .map(error ->
                new FieldIssue(
                    error instanceof org.springframework.validation.FieldError fieldError
                        ? fieldError.getField()
                        : "",
                    error.getDefaultMessage()))
            .toList();
    ProblemDetail problem =
        ProblemDetail.forStatusAndDetail(
            HttpStatus.UNPROCESSABLE_CONTENT, ErrorCode.VALIDATION_FAILED.defaultDetail());
    problem.setProperty("code", ErrorCode.VALIDATION_FAILED.name());
    problem.setProperty("errors", issues);
    return handleExceptionInternal(ex, problem, headers, HttpStatus.UNPROCESSABLE_CONTENT, request);
  }

  @Override
  protected ResponseEntity<Object> handleTypeMismatch(
      TypeMismatchException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
    String name = ex.getPropertyName() != null ? ex.getPropertyName() : "parameter";
    ProblemDetail problem =
        ProblemDetail.forStatusAndDetail(
            HttpStatus.BAD_REQUEST, "The value of '" + name + "' is not valid.");
    return handleExceptionInternal(ex, problem, headers, HttpStatus.BAD_REQUEST, request);
  }

  /** Every Spring-generated error passes through here: add the code, the path, force the type. */
  @Override
  protected ResponseEntity<Object> handleExceptionInternal(
      Exception ex,
      Object body,
      HttpHeaders headers,
      HttpStatusCode statusCode,
      WebRequest request) {
    if (body == null && ex instanceof ErrorResponse errorResponse) {
      body = errorResponse.updateAndGetBody(getMessageSource(), LocaleContextHolder.getLocale());
    }
    ProblemDetail problem =
        body instanceof ProblemDetail existing ? existing : ProblemDetail.forStatus(statusCode);

    ErrorCode fallback = ErrorCode.forStatus(statusCode);
    if (statusCode.is5xxServerError()) {
      problem.setDetail(fallback.defaultDetail());
    }
    if (problem.getProperties() == null || !problem.getProperties().containsKey("code")) {
      problem.setProperty("code", fallback.name());
    }
    if (problem.getInstance() == null && request instanceof ServletWebRequest servletRequest) {
      try {
        problem.setInstance(URI.create(servletRequest.getRequest().getRequestURI()));
      } catch (IllegalArgumentException ignored) {
        // an odd path: leave "instance" out rather than fail the error response
      }
    }

    // Spring 7 leaves "type" unset, which would drop the field from the response.
    if (problem.getType() == null) problem.setType(URI.create("about:blank"));

    // Clients have been sent these titles so far; Spring 7 would derive newer wording.
    if (statusCode.value() == 422) problem.setTitle("Unprocessable Entity");
    if (statusCode.value() == 413) problem.setTitle("Payload Too Large");

    HttpHeaders responseHeaders = new HttpHeaders();
    if (headers != null) {
      responseHeaders.putAll(headers);
    }
    responseHeaders.setContentType(MediaType.APPLICATION_PROBLEM_JSON);
    return super.handleExceptionInternal(ex, problem, responseHeaders, statusCode, request);
  }

  private ResponseEntity<Object> problem(
      Exception ex, ErrorCode code, String detail, WebRequest request) {
    return problem(ex, code, detail, request, Map.of());
  }

  private ResponseEntity<Object> problem(
      Exception ex,
      ErrorCode code,
      String detail,
      WebRequest request,
      Map<String, Object> properties) {
    ProblemDetail problem =
        ProblemDetail.forStatusAndDetail(
            code.status(), detail != null ? detail : code.defaultDetail());
    problem.setProperty("code", code.name());
    properties.forEach(problem::setProperty);
    return handleExceptionInternal(ex, problem, new HttpHeaders(), code.status(), request);
  }
}
