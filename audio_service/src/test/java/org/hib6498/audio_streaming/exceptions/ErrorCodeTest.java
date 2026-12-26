package org.hib6498.audio_streaming.exceptions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class ErrorCodeTest {

  @Test
  void every_code_has_the_status_the_contract_gives_it() {
    assertThat(ErrorCode.UNAUTHENTICATED.status()).isEqualTo(HttpStatus.UNAUTHORIZED);
    assertThat(ErrorCode.TOKEN_EXPIRED.status()).isEqualTo(HttpStatus.UNAUTHORIZED);
    assertThat(ErrorCode.TOKEN_INVALID.status()).isEqualTo(HttpStatus.UNAUTHORIZED);
    assertThat(ErrorCode.FORBIDDEN.status()).isEqualTo(HttpStatus.FORBIDDEN);
    assertThat(ErrorCode.TRACK_NOT_FOUND.status()).isEqualTo(HttpStatus.NOT_FOUND);
    assertThat(ErrorCode.PLAYLIST_NOT_FOUND.status()).isEqualTo(HttpStatus.NOT_FOUND);
    assertThat(ErrorCode.UPLOAD_NOT_FOUND.status()).isEqualTo(HttpStatus.NOT_FOUND);
    assertThat(ErrorCode.USER_NOT_FOUND.status()).isEqualTo(HttpStatus.NOT_FOUND);
    assertThat(ErrorCode.TRACK_NOT_READY.status()).isEqualTo(HttpStatus.CONFLICT);
    assertThat(ErrorCode.INVALID_TRACK_STATE.status()).isEqualTo(HttpStatus.CONFLICT);
    assertThat(ErrorCode.UPLOAD_EXPIRED.status()).isEqualTo(HttpStatus.CONFLICT);
    assertThat(ErrorCode.UPLOAD_OBJECT_MISSING.status()).isEqualTo(HttpStatus.CONFLICT);
    assertThat(ErrorCode.MALFORMED_REQUEST.status()).isEqualTo(HttpStatus.BAD_REQUEST);
    assertThat(ErrorCode.VALIDATION_FAILED.status()).isEqualTo(HttpStatus.UNPROCESSABLE_CONTENT);
    assertThat(ErrorCode.PAYLOAD_TOO_LARGE.status()).isEqualTo(HttpStatus.CONTENT_TOO_LARGE);
    assertThat(ErrorCode.UNSUPPORTED_MEDIA_TYPE.status())
        .isEqualTo(HttpStatus.UNSUPPORTED_MEDIA_TYPE);
    assertThat(ErrorCode.STORAGE_UNAVAILABLE.status()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
    assertThat(ErrorCode.AUTH_UNAVAILABLE.status()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
    assertThat(ErrorCode.INTERNAL_ERROR.status()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
  }

  @Test
  void every_code_has_a_human_sentence() {
    for (ErrorCode code : ErrorCode.values()) {
      assertThat(code.defaultDetail()).as(code.name()).isNotBlank();
    }
  }

  @Test
  void framework_statuses_map_to_codes() {
    assertThat(ErrorCode.forStatus(HttpStatus.BAD_REQUEST)).isEqualTo(ErrorCode.MALFORMED_REQUEST);
    assertThat(ErrorCode.forStatus(HttpStatus.NOT_FOUND)).isEqualTo(ErrorCode.NOT_FOUND);
    assertThat(ErrorCode.forStatus(HttpStatus.METHOD_NOT_ALLOWED))
        .isEqualTo(ErrorCode.METHOD_NOT_ALLOWED);
    assertThat(ErrorCode.forStatus(HttpStatus.NOT_ACCEPTABLE)).isEqualTo(ErrorCode.NOT_ACCEPTABLE);
    assertThat(ErrorCode.forStatus(HttpStatus.CONTENT_TOO_LARGE))
        .isEqualTo(ErrorCode.PAYLOAD_TOO_LARGE);
    assertThat(ErrorCode.forStatus(HttpStatus.UNSUPPORTED_MEDIA_TYPE))
        .isEqualTo(ErrorCode.UNSUPPORTED_MEDIA_TYPE);
    assertThat(ErrorCode.forStatus(HttpStatus.UNPROCESSABLE_CONTENT))
        .isEqualTo(ErrorCode.VALIDATION_FAILED);
    assertThat(ErrorCode.forStatus(HttpStatus.BAD_GATEWAY)).isEqualTo(ErrorCode.INTERNAL_ERROR);
  }

  @Test
  void a_not_found_exception_only_accepts_a_404_code() {
    assertThatThrownBy(() -> new NotFoundException(ErrorCode.FORBIDDEN, "wrong"))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
