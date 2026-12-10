package org.hib6498.audio_streaming.upload;

import org.hib6498.audio_streaming.upload.domain.UploadState;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.hib6498.audio_streaming.configs.JacksonConfig;
import org.hib6498.audio_streaming.exceptions.ApiException;
import org.hib6498.audio_streaming.exceptions.ApiExceptionHandler;
import org.hib6498.audio_streaming.exceptions.ApiExceptionHandler.FieldIssue;
import org.hib6498.audio_streaming.exceptions.ErrorCode;
import org.hib6498.audio_streaming.exceptions.NotFoundException;
import org.hib6498.audio_streaming.exceptions.ValidationFailedException;
import org.hib6498.audio_streaming.track.domain.TrackStatus;
import org.hib6498.audio_streaming.security.AuthenticatedUser;
import org.hib6498.audio_streaming.user.UserRef;
import org.hib6498.audio_streaming.user.UserService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;

/**
 * The HTTP side of the upload endpoints: status codes, headers, response fields and the shape of
 * errors. The service is mocked and there is no Spring context. Who may call what (401 without a
 * token) is covered by SecurityRulesTest.
 */
class UploadControllerTest {

  private static final Instant EXPIRES = Instant.parse("2026-12-01T10:35:30Z");

  private final UploadService uploadService = mock(UploadService.class);
  private final UserService userService = mock(UserService.class);
  private final AuthenticatedUser caller = new AuthenticatedUser(7L);

  private MockMvc mvc;

  @BeforeEach
  void setUp() {
    LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
    validator.afterPropertiesSet();

    Jackson2ObjectMapperBuilder builder = Jackson2ObjectMapperBuilder.json();
    new JacksonConfig().apiJsonCustomizer().customize(builder);
    ObjectMapper mapper = builder.build();

    mvc =
        MockMvcBuilders.standaloneSetup(new UploadController(uploadService, userService))
            .setControllerAdvice(new ApiExceptionHandler())
            .setValidator(validator)
            .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
            .setMessageConverters(new MappingJackson2HttpMessageConverter(mapper))
            .build();

    SecurityContextHolder.getContext()
        .setAuthentication(new UsernamePasswordAuthenticationToken(caller, "", List.of()));
    when(userService.ensureKnown(7L)).thenReturn(new UserRef(7L, "Ada", "/api/v1/users/7/avatar"));
  }

  @AfterEach
  void tearDown() {
    SecurityContextHolder.clearContext();
  }

  // ---------------------------------------------------------------- POST /uploads

  @Test
  void starting_an_upload_is_201_with_a_location_and_the_signing_details() throws Exception {
    when(uploadService.start(eq(7L), any()))
        .thenReturn(
            new CreateUploadResponse(
                100L,
                42L,
                "http://localhost:3900/music-store/uploads/42/source?X-Amz-Signature=abc",
                "PUT",
                Map.of("Content-Type", "audio/mpeg"),
                EXPIRES));

    mvc.perform(
            post("/api/v1/uploads")
                .contextPath("/api/v1")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"title":"Night Drive","contentType":"audio/mpeg","sizeBytes":8421337}
                    """))
        .andExpect(status().isCreated())
        .andExpect(header().string("Location", "/api/v1/uploads/100"))
        .andExpect(jsonPath("$.uploadId").value(100))
        .andExpect(jsonPath("$.trackId").value(42))
        .andExpect(
            jsonPath("$.uploadUrl")
                .value("http://localhost:3900/music-store/uploads/42/source?X-Amz-Signature=abc"))
        .andExpect(jsonPath("$.method").value("PUT"))
        .andExpect(jsonPath("$.headers['Content-Type']").value("audio/mpeg"))
        .andExpect(jsonPath("$.expiresAt").value("2026-12-01T10:35:30Z"));
  }

  @Test
  void the_title_is_trimmed_and_the_content_type_lowercased_before_the_service_sees_them()
      throws Exception {
    when(uploadService.start(eq(7L), any()))
        .thenReturn(new CreateUploadResponse(100L, 42L, "u", "PUT", Map.of(), EXPIRES));

    mvc.perform(
            post("/uploads")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"title":"  Night Drive  ","contentType":"Audio/MPEG","sizeBytes":10}
                    """))
        .andExpect(status().isCreated());

    ArgumentCaptor<CreateUploadRequest> captor = ArgumentCaptor.forClass(CreateUploadRequest.class);
    verify(uploadService).start(eq(7L), captor.capture());
    assertThat(captor.getValue().title()).isEqualTo("Night Drive");
    assertThat(captor.getValue().contentType()).isEqualTo("audio/mpeg");
    assertThat(captor.getValue().sizeBytes()).isEqualTo(10L);
  }

  @Test
  void a_blank_title_is_422_with_the_field_named() throws Exception {
    mvc.perform(
            post("/uploads")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"title":"   ","contentType":"audio/mpeg","sizeBytes":10}
                    """))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
        .andExpect(jsonPath("$.errors[*].field", hasItem("title")));

    verifyNoInteractions(uploadService);
  }

  @Test
  void a_title_longer_than_255_characters_is_422() throws Exception {
    String title = "x".repeat(256);

    mvc.perform(
            post("/uploads")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"title\":\""
                        + title
                        + "\",\"contentType\":\"audio/mpeg\",\"sizeBytes\":10}"))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.errors[*].field", hasItem("title")));
  }

  @Test
  void a_missing_size_is_422() throws Exception {
    mvc.perform(
            post("/uploads")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"title":"t","contentType":"audio/mpeg"}
                    """))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.errors[*].field", hasItem("sizeBytes")));
  }

  @Test
  void a_size_of_zero_is_422() throws Exception {
    mvc.perform(
            post("/uploads")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"title":"t","contentType":"audio/mpeg","sizeBytes":0}
                    """))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.errors[*].field", hasItem("sizeBytes")));
  }

  @Test
  void a_missing_content_type_is_422() throws Exception {
    mvc.perform(
            post("/uploads")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"title":"t","sizeBytes":10}
                    """))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.errors[*].field", hasItem("contentType")));
  }

  @Test
  void a_limit_violation_found_by_the_service_is_422_in_the_same_shape() throws Exception {
    when(uploadService.start(eq(7L), any()))
        .thenThrow(
            new ValidationFailedException(
                List.of(new FieldIssue("contentType", "must be one of: audio/mpeg"))));

    mvc.perform(
            post("/uploads")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"title":"t","contentType":"video/mp4","sizeBytes":10}
                    """))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
        .andExpect(jsonPath("$.errors[0].field").value("contentType"))
        .andExpect(jsonPath("$.errors[0].message").value("must be one of: audio/mpeg"));
  }

  @Test
  void a_body_that_is_not_json_is_400() throws Exception {
    mvc.perform(post("/uploads").contentType(MediaType.APPLICATION_JSON).content("{"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
  }

  // ---------------------------------------------------------------- GET /uploads/{id}

  @Test
  void reading_an_upload_is_200_with_both_statuses() throws Exception {
    when(uploadService.get(100L, 7L))
        .thenReturn(
            new UploadStatusResponse(100L, 42L, UploadState.PENDING, TrackStatus.DRAFT, EXPIRES));

    mvc.perform(get("/uploads/100"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.uploadId").value(100))
        .andExpect(jsonPath("$.trackId").value(42))
        .andExpect(jsonPath("$.status").value("PENDING"))
        .andExpect(jsonPath("$.trackStatus").value("DRAFT"))
        .andExpect(jsonPath("$.expiresAt").value("2026-12-01T10:35:30Z"));
  }

  @Test
  void an_unknown_or_foreign_upload_is_404_upload_not_found() throws Exception {
    when(uploadService.get(100L, 7L))
        .thenThrow(new NotFoundException(ErrorCode.UPLOAD_NOT_FOUND, "The upload was not found."));

    mvc.perform(get("/uploads/100"))
        .andExpect(status().isNotFound())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
        .andExpect(jsonPath("$.code").value("UPLOAD_NOT_FOUND"));
  }

  @Test
  void an_upload_id_that_is_not_a_number_is_400() throws Exception {
    mvc.perform(get("/uploads/abc"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
  }

  // ---------------------------------------------------------------- POST /uploads/{id}/complete

  @Test
  void completing_is_202_with_the_track_status() throws Exception {
    when(uploadService.complete(100L, 7L))
        .thenReturn(new CompleteUploadResponse(42L, TrackStatus.ENCODING));

    mvc.perform(post("/uploads/100/complete"))
        .andExpect(status().isAccepted())
        .andExpect(jsonPath("$.trackId").value(42))
        .andExpect(jsonPath("$.status").value("ENCODING"));
  }

  @Test
  void completing_an_expired_upload_is_409_upload_expired() throws Exception {
    when(uploadService.complete(100L, 7L))
        .thenThrow(new ApiException(ErrorCode.UPLOAD_EXPIRED, "The upload has expired."));

    mvc.perform(post("/uploads/100/complete"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("UPLOAD_EXPIRED"));
  }

  @Test
  void completing_an_unknown_or_foreign_upload_is_404() throws Exception {
    when(uploadService.complete(100L, 7L))
        .thenThrow(new NotFoundException(ErrorCode.UPLOAD_NOT_FOUND, "The upload was not found."));

    mvc.perform(post("/uploads/100/complete"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("UPLOAD_NOT_FOUND"));
  }
}
