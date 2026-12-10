package org.hib6498.audio_streaming.exceptions;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.mock;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.auth0.jwt.exceptions.JWTVerificationException;
import com.auth0.jwt.exceptions.TokenExpiredException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.hib6498.audio_streaming.domain.DomainException;
import org.hib6498.audio_streaming.domain.InvalidInputException;
import org.hib6498.audio_streaming.domain.Issue;
import org.hib6498.audio_streaming.store.StorageException;
import org.hib6498.audio_streaming.track.domain.IllegalTrackTransitionException;
import org.hib6498.audio_streaming.track.domain.NotTrackOwnerException;
import org.hib6498.audio_streaming.track.domain.TrackNotReadyException;
import org.hib6498.audio_streaming.track.domain.TrackNotVisibleException;
import org.hib6498.audio_streaming.track.domain.TrackStatus;
import org.hib6498.audio_streaming.upload.domain.UploadExpiredException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * every error is application/problem+json with a stable "code" (API contract, sections 1 and 7).
 * Uses a tiny controller that throws on demand and no Spring context, so it is fast and needs no
 * Docker.
 */
class ApiExceptionHandlerTest {

  private MockMvc mvc;

  @BeforeEach
  void setUp() {
    LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
    validator.afterPropertiesSet();
    mvc =
        MockMvcBuilders.standaloneSetup(new ThrowingController())
            .setControllerAdvice(new ApiExceptionHandler())
            .setValidator(validator)
            .build();
  }

  // ---- our own exceptions ----

  @Test
  void a_not_found_with_a_specific_code_keeps_that_code() throws Exception {
    mvc.perform(get("/test/track-missing"))
        .andExpect(status().isNotFound())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
        .andExpect(jsonPath("$.type").value("about:blank"))
        .andExpect(jsonPath("$.title").value("Not Found"))
        .andExpect(jsonPath("$.status").value(404))
        .andExpect(jsonPath("$.code").value("TRACK_NOT_FOUND"))
        .andExpect(jsonPath("$.detail").value("No track 42"))
        .andExpect(jsonPath("$.instance").value("/test/track-missing"));
  }

  @Test
  void a_plain_not_found_gets_the_generic_code() throws Exception {
    mvc.perform(get("/test/plain-missing"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"));
  }

  @Test
  void forbidden_is_403() throws Exception {
    mvc.perform(get("/test/forbidden"))
        .andExpect(status().isForbidden())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
        .andExpect(jsonPath("$.code").value("FORBIDDEN"))
        .andExpect(jsonPath("$.detail").value("You do not own this track"));
  }

  @Test
  void not_logged_in_is_401_unauthenticated() throws Exception {
    mvc.perform(get("/test/unauthenticated"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
  }

  @Test
  void a_state_conflict_is_409_with_its_code() throws Exception {
    mvc.perform(get("/test/not-ready"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("TRACK_NOT_READY"));
  }

  // ---- tokens ----

  @Test
  void an_expired_token_is_401_token_expired() throws Exception {
    mvc.perform(get("/test/token-expired"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("TOKEN_EXPIRED"));
  }

  @Test
  void any_other_bad_token_is_401_token_invalid_and_does_not_echo_the_library_message()
      throws Exception {
    mvc.perform(get("/test/token-invalid"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("TOKEN_INVALID"))
        .andExpect(content().string(not(containsString("library-internal-message"))));
  }

  // ---- Spring Security exceptions must not turn into 500 ----

  @Test
  void access_denied_thrown_from_a_controller_is_403_not_500() throws Exception {
    mvc.perform(get("/test/access-denied"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("FORBIDDEN"));
  }

  @Test
  void an_authentication_exception_thrown_from_a_controller_is_401_not_500() throws Exception {
    mvc.perform(get("/test/authentication"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
  }

  // ---- 5xx never leaks internals ----

  @Test
  void an_unexpected_exception_is_a_generic_500() throws Exception {
    mvc.perform(get("/test/boom"))
        .andExpect(status().isInternalServerError())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
        .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
        .andExpect(jsonPath("$.detail").value("An unexpected error occurred."))
        .andExpect(content().string(not(containsString("secret-internal-detail"))));
  }

  @Test
  void a_storage_failure_is_503_and_does_not_leak_the_message() throws Exception {
    mvc.perform(get("/test/storage"))
        .andExpect(status().isServiceUnavailable())
        .andExpect(jsonPath("$.code").value("STORAGE_UNAVAILABLE"))
        .andExpect(content().string(not(containsString("bucket-secret-name"))));
  }

  // ---- business rules (the domain says which contract code; this is where it becomes a status) ----

  @Test
  void a_track_the_caller_may_not_see_is_404_track_not_found() throws Exception {
    mvc.perform(get("/test/rule-not-visible"))
        .andExpect(status().isNotFound())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
        .andExpect(jsonPath("$.code").value("TRACK_NOT_FOUND"))
        .andExpect(jsonPath("$.detail").value("The track was not found."));
  }

  @Test
  void a_track_that_is_not_yours_is_403_forbidden() throws Exception {
    mvc.perform(get("/test/rule-not-owner"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("FORBIDDEN"))
        .andExpect(jsonPath("$.detail").value("You do not own this track"));
  }

  @Test
  void a_track_that_is_not_ready_is_409() throws Exception {
    mvc.perform(get("/test/rule-not-ready"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("TRACK_NOT_READY"));
  }

  @Test
  void a_step_the_lifecycle_does_not_allow_is_409_invalid_track_state() throws Exception {
    mvc.perform(get("/test/rule-transition"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("INVALID_TRACK_STATE"))
        .andExpect(jsonPath("$.detail").value("Track 7 is READY and cannot start encoding."));
  }

  @Test
  void an_expired_upload_is_409() throws Exception {
    mvc.perform(get("/test/rule-upload-expired"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("UPLOAD_EXPIRED"));
  }

  @Test
  void invalid_input_found_by_a_rule_is_422_with_every_problem() throws Exception {
    mvc.perform(get("/test/rule-invalid"))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
        .andExpect(jsonPath("$.errors[*].field", containsInAnyOrder("title", "sizeBytes")))
        .andExpect(jsonPath("$.errors[0].message").isNotEmpty());
  }

  @Test
  void a_rule_that_names_a_code_the_contract_does_not_have_is_a_500_that_hides_its_text()
      throws Exception {
    mvc.perform(get("/test/rule-unknown-code"))
        .andExpect(status().isInternalServerError())
        .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
        .andExpect(content().string(not(containsString("secret-rule-text"))));
  }

  // ---- validation ----

  @Test
  void a_body_that_breaks_the_rules_is_422_with_one_entry_per_field() throws Exception {
    mvc.perform(
            post("/test/validate")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"   \",\"note\":\"far too long\"}"))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
        .andExpect(jsonPath("$.errors[*].field", containsInAnyOrder("title", "note")))
        .andExpect(jsonPath("$.errors[0].message").isNotEmpty());
  }

  @Test
  void a_valid_body_passes() throws Exception {
    mvc.perform(
            post("/test/validate")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"ok\",\"note\":\"ok\"}"))
        .andExpect(status().isOk());
  }

  // ---- framework errors get a code too ----

  @Test
  void unparseable_json_is_400_malformed_request() throws Exception {
    mvc.perform(post("/test/validate").contentType(MediaType.APPLICATION_JSON).content("{bad"))
        .andExpect(status().isBadRequest())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
        .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
  }

  @Test
  void a_path_value_of_the_wrong_type_is_400_without_java_class_names() throws Exception {
    mvc.perform(get("/test/typed/abc"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"))
        .andExpect(content().string(not(containsString("java.lang"))));
  }

  @Test
  void the_wrong_method_is_405_and_keeps_the_allow_header() throws Exception {
    mvc.perform(post("/test/forbidden"))
        .andExpect(status().isMethodNotAllowed())
        .andExpect(header().exists("Allow"))
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
        .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
  }

  @Test
  void the_wrong_content_type_is_415() throws Exception {
    mvc.perform(post("/test/validate").contentType(MediaType.TEXT_PLAIN).content("hello"))
        .andExpect(status().isUnsupportedMediaType())
        .andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"));
  }

  @Test
  void the_error_is_problem_json_even_when_the_client_accepts_several_types() throws Exception {
    mvc.perform(get("/test/track-missing").header("Accept", "application/json, text/plain, */*"))
        .andExpect(status().isNotFound())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
        .andExpect(jsonPath("$.code").value("TRACK_NOT_FOUND"));
  }

  // ---- a controller that throws on demand ----

  record Body(@NotBlank String title, @Size(max = 5) String note) {}

  @RestController
  @RequestMapping("/test")
  static class ThrowingController {
    @GetMapping("/rule-not-visible")
    void ruleNotVisible() {
      throw new TrackNotVisibleException();
    }

    @GetMapping("/rule-not-owner")
    void ruleNotOwner() {
      throw new NotTrackOwnerException();
    }

    @GetMapping("/rule-not-ready")
    void ruleNotReady() {
      throw new TrackNotReadyException();
    }

    @GetMapping("/rule-transition")
    void ruleTransition() {
      throw new IllegalTrackTransitionException(7L, TrackStatus.READY, "start encoding");
    }

    @GetMapping("/rule-upload-expired")
    void ruleUploadExpired() {
      throw new UploadExpiredException();
    }

    @GetMapping("/rule-invalid")
    void ruleInvalid() {
      throw new InvalidInputException(
          List.of(new Issue("title", "must not be blank"), new Issue("sizeBytes", "too big")));
    }

    @GetMapping("/rule-unknown-code")
    void ruleUnknownCode() {
      throw new DomainException("NO_SUCH_CODE", "secret-rule-text");
    }

    @GetMapping("/track-missing")
    void trackMissing() {
      throw new NotFoundException(ErrorCode.TRACK_NOT_FOUND, "No track 42");
    }

    @GetMapping("/plain-missing")
    void plainMissing() {
      throw new NotFoundException("Nothing here");
    }

    @GetMapping("/forbidden")
    void forbidden() {
      throw new ForbiddenException("You do not own this track");
    }

    @GetMapping("/unauthenticated")
    void unauthenticated() {
      throw new UnauthorizedAccessException("You are not logged in.");
    }

    @GetMapping("/not-ready")
    void notReady() {
      throw new ApiException(ErrorCode.TRACK_NOT_READY, "The track is not ready.");
    }

    @GetMapping("/token-expired")
    void tokenExpired() {
      throw mock(TokenExpiredException.class);
    }

    @GetMapping("/token-invalid")
    void tokenInvalid() {
      throw new JWTVerificationException("library-internal-message");
    }

    @GetMapping("/access-denied")
    void accessDenied() {
      throw new AccessDeniedException("denied");
    }

    @GetMapping("/authentication")
    void authentication() {
      throw new BadCredentialsException("bad");
    }

    @GetMapping("/boom")
    void boom() {
      throw new IllegalStateException("secret-internal-detail");
    }

    @GetMapping("/storage")
    void storage() {
      throw new StorageException("bucket-secret-name exploded");
    }

    @PostMapping("/validate")
    void validate(@Valid @RequestBody Body body) {}

    @GetMapping("/typed/{id}")
    void typed(@PathVariable Long id) {}
  }
}
