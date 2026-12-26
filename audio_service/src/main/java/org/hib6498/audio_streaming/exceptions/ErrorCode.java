package org.hib6498.audio_streaming.exceptions;

import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;

/** The stable error codes. Clients branch on the name. */
public enum ErrorCode {
  UNAUTHENTICATED(HttpStatus.UNAUTHORIZED, "Authentication is required."),
  TOKEN_EXPIRED(HttpStatus.UNAUTHORIZED, "The access token has expired."),
  TOKEN_INVALID(HttpStatus.UNAUTHORIZED, "The access token is not valid."),
  FORBIDDEN(HttpStatus.FORBIDDEN, "You are not allowed to do this."),
  NOT_FOUND(HttpStatus.NOT_FOUND, "The resource was not found."),
  TRACK_NOT_FOUND(HttpStatus.NOT_FOUND, "The track was not found."),
  PLAYLIST_NOT_FOUND(HttpStatus.NOT_FOUND, "The playlist was not found."),
  UPLOAD_NOT_FOUND(HttpStatus.NOT_FOUND, "The upload was not found."),
  USER_NOT_FOUND(HttpStatus.NOT_FOUND, "The user was not found."),
  METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "This method is not allowed here."),
  NOT_ACCEPTABLE(HttpStatus.NOT_ACCEPTABLE, "The requested response format is not available."),
  TRACK_NOT_READY(HttpStatus.CONFLICT, "The track is not ready."),
  INVALID_TRACK_STATE(HttpStatus.CONFLICT, "The track is not in a state that allows this."),
  UPLOAD_EXPIRED(HttpStatus.CONFLICT, "The upload has expired. Start a new upload."),
  UPLOAD_OBJECT_MISSING(HttpStatus.CONFLICT, "The uploaded file was not found in storage."),
  MALFORMED_REQUEST(HttpStatus.BAD_REQUEST, "The request could not be understood."),
  VALIDATION_FAILED(HttpStatus.UNPROCESSABLE_CONTENT, "The request is not valid."),
  PAYLOAD_TOO_LARGE(HttpStatus.CONTENT_TOO_LARGE, "The uploaded file is too large."),
  UNSUPPORTED_MEDIA_TYPE(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "This content type is not supported."),
  RATE_LIMITED(HttpStatus.TOO_MANY_REQUESTS, "Too many requests. Try again shortly."),
  STORAGE_UNAVAILABLE(
      HttpStatus.SERVICE_UNAVAILABLE, "Object storage is temporarily unavailable. Try again."),
  AUTH_UNAVAILABLE(
      HttpStatus.SERVICE_UNAVAILABLE, "The user service is temporarily unavailable. Try again."),
  INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "An unexpected error occurred.");

  private final HttpStatus status;
  private final String defaultDetail;

  ErrorCode(HttpStatus status, String defaultDetail) {
    this.status = status;
    this.defaultDetail = defaultDetail;
  }

  public HttpStatus status() {
    return status;
  }

  public String defaultDetail() {
    return defaultDetail;
  }

  /** The code for an error that Spring itself produced, chosen by its status. */
  public static ErrorCode forStatus(HttpStatusCode status) {
    return switch (status.value()) {
      case 400 -> MALFORMED_REQUEST;
      case 404 -> NOT_FOUND;
      case 405 -> METHOD_NOT_ALLOWED;
      case 406 -> NOT_ACCEPTABLE;
      case 413 -> PAYLOAD_TOO_LARGE;
      case 415 -> UNSUPPORTED_MEDIA_TYPE;
      case 422 -> VALIDATION_FAILED;
      case 429 -> RATE_LIMITED;
      case 503 -> STORAGE_UNAVAILABLE;
      default -> INTERNAL_ERROR;
    };
  }
}
