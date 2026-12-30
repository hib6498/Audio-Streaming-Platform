package org.hib6498.gateway;

import java.net.http.HttpTimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.client.ResourceAccessException;

/**
 * Answers for a service that could not answer, in the problem format the services use, so clients
 * can read a stable "code". Responses a service did send are passed on untouched and never get here.
 */
@RestControllerAdvice
class UpstreamErrorHandler {

  private static final Logger log = LoggerFactory.getLogger(UpstreamErrorHandler.class);

  @ExceptionHandler(ResourceAccessException.class)
  ResponseEntity<ProblemDetail> handle(ResourceAccessException ex) {
    boolean timedOut = isTimeout(ex);
    HttpStatus status = timedOut ? HttpStatus.GATEWAY_TIMEOUT : HttpStatus.BAD_GATEWAY;
    log.warn("Upstream request failed with {}", status.value(), ex);

    ProblemDetail problem =
        ProblemDetail.forStatusAndDetail(
            status,
            timedOut ? "The service took too long to answer." : "The service is unavailable.");
    problem.setProperty("code", timedOut ? "UPSTREAM_TIMEOUT" : "UPSTREAM_UNAVAILABLE");

    return ResponseEntity.status(status)
        .header(CorrelationIdFilter.HEADER, MDC.get(CorrelationIdFilter.MDC_KEY))
        .body(problem);
  }

  private static boolean isTimeout(Throwable error) {
    for (Throwable cause = error; cause != null; cause = cause.getCause()) {
      if (cause instanceof HttpTimeoutException) {
        return true;
      }
    }
    return false;
  }
}
