package org.hib6498.audio_streaming.track;

import static org.hamcrest.Matchers.hasKey;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import org.hib6498.audio_streaming.cache.Uncached;
import org.hib6498.audio_streaming.ratelimit.AudioLimits;
import org.hib6498.audio_streaming.api.PageParams;
import org.hib6498.audio_streaming.api.PageResponse;
import org.hib6498.audio_streaming.configs.JacksonConfig;
import org.hib6498.audio_streaming.exceptions.ApiException;
import org.hib6498.audio_streaming.exceptions.ApiExceptionHandler;
import org.hib6498.audio_streaming.exceptions.ErrorCode;
import org.hib6498.audio_streaming.exceptions.NotFoundException;
import org.hib6498.audio_streaming.security.AuthenticatedUser;
import org.hib6498.audio_streaming.track.domain.TrackStatus;
import org.hib6498.audio_streaming.track.dtos.StreamUrlResponse;
import org.hib6498.audio_streaming.track.dtos.TrackResponse;
import org.hib6498.audio_streaming.user.UserRef;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.json.JsonMapper;

/**
 * The HTTP side of the track read endpoints. The service is mocked and there is no Spring context.
 * Who may call what (401 without a token) is covered by SecurityRulesTest; the visibility rule
 * itself by TrackQueryServiceTest.
 */
class TrackQueryControllerTest {

  private static final Instant CREATED = Instant.parse("2026-12-01T10:15:30Z");
  private static final UserRef ADA = new UserRef(7L, "Ada", "/api/v1/users/7/avatar");
  private static final UserRef BO = new UserRef(9L, "Bo", "/api/v1/users/9/avatar");

  private final TrackQueryService service = mock(TrackQueryService.class);
  private final AuthenticatedUser caller = new AuthenticatedUser(7L);

  private MockMvc mvc;

  @BeforeEach
  void setUp() {
    JsonMapper.Builder builder = JsonMapper.builder().configureForJackson2();
    new JacksonConfig().apiJsonCustomizer().customize(builder);

    mvc =
        MockMvcBuilders.standaloneSetup(new TrackQueryController(service, mock(AudioLimits.class), Uncached.responses()))
            .setControllerAdvice(new ApiExceptionHandler())
            .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
            .setMessageConverters(new JacksonJsonHttpMessageConverter(builder))
            .build();
  }

  @AfterEach
  void tearDown() {
    SecurityContextHolder.clearContext();
  }

  private void signIn() {
    SecurityContextHolder.getContext()
        .setAuthentication(new UsernamePasswordAuthenticationToken(caller, "", List.of()));
  }

  // ---------------------------------------------------------------- GET /tracks

  @Test
  void the_public_list_is_200_with_the_page_envelope_and_every_track_field() throws Exception {
    when(service.listReady(new PageParams(0, 20)))
        .thenReturn(new PageResponse<>(List.of(track(TrackStatus.READY)), 0, 20, 1, 1));

    mvc.perform(get("/tracks"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.page").value(0))
        .andExpect(jsonPath("$.size").value(20))
        .andExpect(jsonPath("$.totalItems").value(1))
        .andExpect(jsonPath("$.totalPages").value(1))
        .andExpect(jsonPath("$.items[0].trackId").value(42))
        .andExpect(jsonPath("$.items[0].title").value("Night Drive"))
        .andExpect(jsonPath("$.items[0].status").value("READY"))
        .andExpect(jsonPath("$.items[0].createdAt").value("2026-12-01T10:15:30Z"))
        .andExpect(jsonPath("$.items[0].owner.userId").value(7))
        .andExpect(jsonPath("$.items[0].owner.displayName").value("Ada"))
        .andExpect(jsonPath("$.items[0].owner.avatarUrl").value("/api/v1/users/7/avatar"))
        .andExpect(jsonPath("$.items[0].featuredArtists[0].userId").value(9))
        .andExpect(jsonPath("$.items[0].artworkUrl").value("/api/v1/tracks/42/artwork"))
        .andExpect(jsonPath("$.items[0]", hasKey("failureReason")))
        .andExpect(jsonPath("$.items[0].failureReason").doesNotExist());
  }

  @Test
  void page_and_size_are_passed_on_and_a_large_size_is_clamped_to_100() throws Exception {
    when(service.listReady(any())).thenReturn(new PageResponse<>(List.of(), 2, 100, 0, 0));

    mvc.perform(get("/tracks?page=2&size=1000")).andExpect(status().isOk());

    verify(service).listReady(new PageParams(2, 100));
  }

  @Test
  void a_negative_page_is_400_malformed_request() throws Exception {
    mvc.perform(get("/tracks?page=-1"))
        .andExpect(status().isBadRequest())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
        .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));

    verifyNoInteractions(service);
  }

  @Test
  void a_size_of_zero_or_a_non_number_is_400() throws Exception {
    mvc.perform(get("/tracks?size=0"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
    mvc.perform(get("/tracks?size=many"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
  }

  // ---------------------------------------------------------------- GET /tracks/{id}

  @Test
  void an_anonymous_caller_is_passed_to_the_service_as_null() throws Exception {
    when(service.get(eq(42L), isNull())).thenReturn(track(TrackStatus.READY));

    mvc.perform(get("/tracks/42"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.trackId").value(42));
  }

  @Test
  void a_logged_in_caller_is_passed_to_the_service_by_id() throws Exception {
    signIn();
    when(service.get(42L, 7L)).thenReturn(track(TrackStatus.FAILED));

    mvc.perform(get("/tracks/42"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("FAILED"));
  }

  @Test
  void a_track_the_caller_may_not_see_is_404_track_not_found() throws Exception {
    when(service.get(eq(42L), isNull()))
        .thenThrow(new NotFoundException(ErrorCode.TRACK_NOT_FOUND, "The track was not found."));

    mvc.perform(get("/tracks/42"))
        .andExpect(status().isNotFound())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
        .andExpect(jsonPath("$.code").value("TRACK_NOT_FOUND"));
  }

  @Test
  void a_track_id_that_is_not_a_number_is_400() throws Exception {
    mvc.perform(get("/tracks/abc"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
  }

  // ---------------------------------------------------------------- stream-url

  @Test
  void the_stream_url_is_200_with_the_url_and_its_expiry() throws Exception {
    when(service.streamUrl(eq(42L), isNull()))
        .thenReturn(
            new StreamUrlResponse(
                "http://localhost:3900/music-store/tracks/42/audio.ogg?X-Amz-Signature=abc",
                Instant.parse("2026-12-01T10:35:30Z")));

    mvc.perform(get("/tracks/42/stream-url"))
        .andExpect(status().isOk())
        .andExpect(
            org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                .string("Cache-Control", "no-store"))
        .andExpect(
            jsonPath("$.url")
                .value("http://localhost:3900/music-store/tracks/42/audio.ogg?X-Amz-Signature=abc"))
        .andExpect(jsonPath("$.expiresAt").value("2026-12-01T10:35:30Z"));
  }

  @Test
  void the_stream_url_of_a_track_that_is_not_ready_is_409_track_not_ready() throws Exception {
    signIn();
    when(service.streamUrl(42L, 7L))
        .thenThrow(
            new ApiException(ErrorCode.TRACK_NOT_READY, ErrorCode.TRACK_NOT_READY.defaultDetail()));

    mvc.perform(get("/tracks/42/stream-url"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("TRACK_NOT_READY"));
  }

  @Test
  void the_stream_url_of_a_track_the_caller_may_not_see_is_404() throws Exception {
    when(service.streamUrl(eq(42L), isNull()))
        .thenThrow(new NotFoundException(ErrorCode.TRACK_NOT_FOUND, "The track was not found."));

    mvc.perform(get("/tracks/42/stream-url"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("TRACK_NOT_FOUND"));
  }

  // ---------------------------------------------------------------- GET /me/tracks

  @Test
  void my_tracks_without_a_filter_ask_for_every_status() throws Exception {
    signIn();
    when(service.listOwn(7L, null, new PageParams(0, 20)))
        .thenReturn(new PageResponse<>(List.of(track(TrackStatus.ENCODING)), 0, 20, 1, 1));

    mvc.perform(get("/me/tracks"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items[0].status").value("ENCODING"));
  }

  @Test
  void my_tracks_can_be_filtered_by_status() throws Exception {
    signIn();
    when(service.listOwn(7L, TrackStatus.FAILED, new PageParams(1, 5)))
        .thenReturn(new PageResponse<>(List.of(), 1, 5, 6, 2));

    mvc.perform(get("/me/tracks?status=FAILED&page=1&size=5"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.page").value(1))
        .andExpect(jsonPath("$.totalItems").value(6));

    verify(service).listOwn(7L, TrackStatus.FAILED, new PageParams(1, 5));
  }

  @Test
  void a_status_that_does_not_exist_is_400_malformed_request() throws Exception {
    signIn();

    mvc.perform(get("/me/tracks?status=ARCHIVED"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));

    verifyNoInteractions(service);
  }

  // ---------------------------------------------------------------- helpers

  private static TrackResponse track(TrackStatus status) {
    return new TrackResponse(
        42L, "Night Drive", status, CREATED, ADA, List.of(BO), "/api/v1/tracks/42/artwork", null);
  }
}
