package org.hib6498.audio_streaming.track;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.hib6498.audio_streaming.api.ApiPaths;
import org.hib6498.audio_streaming.configs.JacksonConfig;
import org.hib6498.audio_streaming.exceptions.ApiException;
import org.hib6498.audio_streaming.exceptions.ApiExceptionHandler;
import org.hib6498.audio_streaming.exceptions.ApiExceptionHandler.FieldIssue;
import org.hib6498.audio_streaming.exceptions.ErrorCode;
import org.hib6498.audio_streaming.exceptions.ForbiddenException;
import org.hib6498.audio_streaming.exceptions.NotFoundException;
import org.hib6498.audio_streaming.exceptions.ValidationFailedException;
import org.hib6498.audio_streaming.security.AuthenticatedUser;
import org.hib6498.audio_streaming.store.ObjectStorage;
import org.hib6498.audio_streaming.track.domain.TrackStatus;
import org.hib6498.audio_streaming.track.dtos.PatchTrackRequest;
import org.hib6498.audio_streaming.user.UserRef;
import org.hib6498.audio_streaming.user.UserService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.converter.ResourceHttpMessageConverter;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * The HTTP side of the track write endpoints and the artwork download. The services are mocked and
 * there is no Spring context. Who may call what (401 without a token) is covered by
 * SecurityRulesTest; the ownership and validation rules by the service tests.
 */
class TrackCommandControllerTest {

  private static final Instant CREATED = Instant.parse("2026-12-01T10:15:30Z");

  private final TrackService trackService = mock(TrackService.class);
  private final TrackArtworkService artworkService = mock(TrackArtworkService.class);
  private final UserService userService = mock(UserService.class);
  private final TrackRepository trackRepository = mock(TrackRepository.class);
  private final AuthenticatedUser caller = new AuthenticatedUser(7L);

  private MockMvc mvc;

  @BeforeEach
  void setUp() {
    Jackson2ObjectMapperBuilder builder = Jackson2ObjectMapperBuilder.json();
    new JacksonConfig().apiJsonCustomizer().customize(builder);
    ObjectMapper mapper = builder.build();

    when(userService.refs(any()))
        .thenReturn(
            Map.of(
                7L, new UserRef(7L, "Ada", "/api/v1/users/7/avatar"),
                9L, new UserRef(9L, "Bo", "/api/v1/users/9/avatar")));
    TrackQueryService queryService =
        new TrackQueryService(
            trackRepository,
            mock(TrackUserRepository.class),
            mock(ObjectStorage.class),
            new TrackResponseMapper(new ApiPaths("/api/v1")),
            userService,
            Duration.ofMinutes(20));

    // The service answers with the updated track; here that answer is built from the stored row.
    when(trackService.updateTrack(eq(42L), eq(7L), any()))
        .thenAnswer(call -> queryService.get(42L, 7L));

    mvc =
        MockMvcBuilders.standaloneSetup(new TrackCommandController(trackService, artworkService))
            .setControllerAdvice(new ApiExceptionHandler())
            .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
            .setMessageConverters(
                new ResourceHttpMessageConverter(), new MappingJackson2HttpMessageConverter(mapper))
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

  // ---------------------------------------------------------------- PATCH /tracks/{id}

  @Test
  void updating_is_200_with_the_whole_track() throws Exception {
    signIn();
    when(trackRepository.findByIdWithFeatures(42L)).thenReturn(Optional.of(updatedTrack()));

    mvc.perform(
            patch("/tracks/42")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"Night Drive (Remastered)\",\"featuredArtistIds\":[9]}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.trackId").value(42))
        .andExpect(jsonPath("$.title").value("Night Drive (Remastered)"))
        .andExpect(jsonPath("$.status").value("READY"))
        .andExpect(jsonPath("$.owner.userId").value(7))
        .andExpect(jsonPath("$.featuredArtists[0].userId").value(9))
        .andExpect(jsonPath("$.artworkUrl").value("/api/v1/tracks/42/artwork"));
  }

  @Test
  void an_absent_field_reaches_the_service_as_absent_and_a_null_one_as_present() throws Exception {
    signIn();
    when(trackRepository.findByIdWithFeatures(42L)).thenReturn(Optional.of(updatedTrack()));

    mvc.perform(patch("/tracks/42").contentType(MediaType.APPLICATION_JSON).content("{}"))
        .andExpect(status().isOk());
    mvc.perform(
            patch("/tracks/42").contentType(MediaType.APPLICATION_JSON).content("{\"title\":null}"))
        .andExpect(status().isOk());
    mvc.perform(
            patch("/tracks/42")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"featuredArtistIds\":[]}"))
        .andExpect(status().isOk());

    ArgumentCaptor<PatchTrackRequest> captor = ArgumentCaptor.forClass(PatchTrackRequest.class);
    verify(trackService, org.mockito.Mockito.times(3))
        .updateTrack(eq(42L), eq(7L), captor.capture());
    PatchTrackRequest empty = captor.getAllValues().get(0);
    PatchTrackRequest nullTitle = captor.getAllValues().get(1);
    PatchTrackRequest emptyList = captor.getAllValues().get(2);

    assertThat(empty.hasTitle()).isFalse();
    assertThat(empty.hasFeaturedArtistIds()).isFalse();
    assertThat(nullTitle.hasTitle()).isTrue();
    assertThat(nullTitle.title()).isNull();
    assertThat(nullTitle.hasFeaturedArtistIds()).isFalse();
    assertThat(emptyList.hasFeaturedArtistIds()).isTrue();
    assertThat(emptyList.featuredArtistIds()).isEmpty();
    assertThat(emptyList.hasTitle()).isFalse();
  }

  @Test
  void a_rule_violation_is_422_with_the_fields_named() throws Exception {
    signIn();
    doThrow(
            new ValidationFailedException(
                List.of(new FieldIssue("featuredArtistIds", "must not contain the owner"))))
        .when(trackService)
        .updateTrack(eq(42L), eq(7L), any());

    mvc.perform(
            patch("/tracks/42")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"featuredArtistIds\":[7]}"))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
        .andExpect(jsonPath("$.errors[0].field").value("featuredArtistIds"));
  }

  @Test
  void patching_someone_elses_published_track_is_403() throws Exception {
    signIn();
    doThrow(new ForbiddenException("You do not own this track"))
        .when(trackService)
        .updateTrack(eq(42L), eq(7L), any());

    mvc.perform(
            patch("/tracks/42")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"x\"}"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("FORBIDDEN"));
  }

  @Test
  void patching_a_track_that_does_not_exist_for_the_caller_is_404() throws Exception {
    signIn();
    doThrow(new NotFoundException(ErrorCode.TRACK_NOT_FOUND, "no"))
        .when(trackService)
        .updateTrack(eq(42L), eq(7L), any());

    mvc.perform(
            patch("/tracks/42")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"x\"}"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("TRACK_NOT_FOUND"));
  }

  @Test
  void a_body_that_is_not_json_is_400() throws Exception {
    signIn();

    mvc.perform(patch("/tracks/42").contentType(MediaType.APPLICATION_JSON).content("{"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));

    verifyNoInteractions(trackService);
  }

  // ---------------------------------------------------------------- PUT /tracks/{id}/artwork

  @Test
  void uploading_artwork_is_204_with_no_body() throws Exception {
    signIn();
    MockMultipartFile file = new MockMultipartFile("file", "c.png", "image/png", new byte[] {1, 2});

    mvc.perform(multipart(HttpMethod.PUT, "/tracks/42/artwork").file(file))
        .andExpect(status().isNoContent())
        .andExpect(content().string(""));

    ArgumentCaptor<org.springframework.web.multipart.MultipartFile> captor =
        ArgumentCaptor.forClass(org.springframework.web.multipart.MultipartFile.class);
    verify(artworkService).replace(eq(42L), eq(7L), captor.capture());
    assertThat(captor.getValue().getOriginalFilename()).isEqualTo("c.png");
    assertThat(captor.getValue().getContentType()).isEqualTo("image/png");
  }

  @Test
  void a_missing_file_part_reaches_the_service_as_null_and_comes_back_422() throws Exception {
    signIn();
    org.mockito.Mockito.doThrow(
            new ValidationFailedException(List.of(new FieldIssue("file", "is required"))))
        .when(artworkService)
        .replace(eq(42L), eq(7L), isNull());

    mvc.perform(multipart(HttpMethod.PUT, "/tracks/42/artwork"))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.errors[0].field").value("file"));
  }

  @Test
  void artwork_that_is_too_large_or_the_wrong_type_is_413_and_415() throws Exception {
    signIn();
    MockMultipartFile file = new MockMultipartFile("file", "c.png", "image/png", new byte[] {1});
    org.mockito.Mockito.doThrow(new ApiException(ErrorCode.PAYLOAD_TOO_LARGE, "too big"))
        .doThrow(new ApiException(ErrorCode.UNSUPPORTED_MEDIA_TYPE, "wrong type"))
        .when(artworkService)
        .replace(eq(42L), eq(7L), any());

    mvc.perform(multipart(HttpMethod.PUT, "/tracks/42/artwork").file(file))
        .andExpect(status().isPayloadTooLarge())
        .andExpect(jsonPath("$.code").value("PAYLOAD_TOO_LARGE"));
    mvc.perform(multipart(HttpMethod.PUT, "/tracks/42/artwork").file(file))
        .andExpect(status().isUnsupportedMediaType())
        .andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"));
  }

  // ---------------------------------------------------------------- GET /tracks/{id}/artwork

  @Test
  void artwork_is_200_with_the_image_and_its_real_content_type_for_an_anonymous_caller()
      throws Exception {
    when(artworkService.get(eq(42L), isNull()))
        .thenReturn(
            TrackArtworkService.Artwork.fixed(
                "\"v1\"",
                true,
                new ByteArrayResource(new byte[] {9, 8, 7}),
                MediaType.parseMediaType("image/webp")));

    mvc.perform(get("/tracks/42/artwork"))
        .andExpect(status().isOk())
        .andExpect(header().string("Content-Type", "image/webp"))
        .andExpect(content().bytes(new byte[] {9, 8, 7}));
  }

  @Test
  void artwork_of_a_track_the_caller_may_not_see_is_404() throws Exception {
    signIn();
    when(artworkService.get(42L, 7L))
        .thenThrow(new NotFoundException(ErrorCode.TRACK_NOT_FOUND, "no"));

    mvc.perform(get("/tracks/42/artwork"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("TRACK_NOT_FOUND"));
  }

  // ---------------------------------------------------------------- DELETE /tracks/{id}

  @Test
  void deleting_is_204_with_no_body() throws Exception {
    signIn();

    mvc.perform(delete("/tracks/42"))
        .andExpect(status().isNoContent())
        .andExpect(content().string(""));

    verify(trackService).deleteTrack(42L, 7L);
  }

  @Test
  void deleting_someone_elses_published_track_is_403_and_a_missing_one_404() throws Exception {
    signIn();
    org.mockito.Mockito.doThrow(new ForbiddenException("You do not own this track"))
        .doThrow(new NotFoundException(ErrorCode.TRACK_NOT_FOUND, "no"))
        .when(trackService)
        .deleteTrack(42L, 7L);

    mvc.perform(delete("/tracks/42"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    mvc.perform(delete("/tracks/42"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("TRACK_NOT_FOUND"));
  }

  // ---------------------------------------------------------------- helpers

  private static TrackEntity updatedTrack() {
    TrackEntity track =
        new TrackEntity()
            .setTrackId(42L)
            .setTitle("Night Drive (Remastered)")
            .setTrackStatus(TrackStatus.READY)
            .setCreatedAt(Timestamp.from(CREATED));
    track.setFeatures(
        new ArrayList<>(
            List.of(
                TrackUserEntity.of(track, 7L, TrackRole.OWNER),
                TrackUserEntity.of(track, 9L, TrackRole.FEATURE))));
    return track;
  }

  @Test
  void artwork_of_a_published_track_has_a_tag_and_may_be_cached_by_everyone() throws Exception {
    when(artworkService.get(eq(42L), isNull()))
        .thenReturn(
            TrackArtworkService.Artwork.fixed(
                "\"v1\"", true, new ByteArrayResource(new byte[] {1}), MediaType.IMAGE_PNG));

    mvc.perform(get("/tracks/42/artwork"))
        .andExpect(status().isOk())
        .andExpect(header().string("ETag", "\"v1\""))
        .andExpect(
            header().string("Cache-Control", org.hamcrest.Matchers.containsString("max-age=60")))
        .andExpect(
            header().string("Cache-Control", org.hamcrest.Matchers.containsString("public")));
  }

  @Test
  void artwork_of_a_track_that_is_not_published_is_never_kept_without_asking() throws Exception {
    signIn();
    when(artworkService.get(42L, 7L))
        .thenReturn(
            TrackArtworkService.Artwork.fixed(
                "\"d1\"", false, new ByteArrayResource(new byte[] {1}), MediaType.IMAGE_PNG));

    mvc.perform(get("/tracks/42/artwork"))
        .andExpect(status().isOk())
        .andExpect(
            header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-cache")))
        .andExpect(
            header().string("Cache-Control", org.hamcrest.Matchers.containsString("private")));
  }

  @Test
  void a_request_that_already_has_the_current_artwork_gets_304_and_the_image_is_not_read()
      throws Exception {
    when(artworkService.get(eq(42L), isNull()))
        .thenReturn(
            new TrackArtworkService.Artwork(
                "\"v1\"",
                true,
                () -> {
                  throw new AssertionError("the image must not be read for a 304");
                }));

    mvc.perform(get("/tracks/42/artwork").header("If-None-Match", "\"v1\""))
        .andExpect(status().isNotModified())
        .andExpect(header().string("ETag", "\"v1\""))
        .andExpect(content().bytes(new byte[0]));
  }

  @Test
  void a_request_with_an_older_tag_gets_the_image() throws Exception {
    when(artworkService.get(eq(42L), isNull()))
        .thenReturn(
            TrackArtworkService.Artwork.fixed(
                "\"v2\"", true, new ByteArrayResource(new byte[] {5}), MediaType.IMAGE_PNG));

    mvc.perform(get("/tracks/42/artwork").header("If-None-Match", "\"v1\""))
        .andExpect(status().isOk())
        .andExpect(header().string("ETag", "\"v2\""))
        .andExpect(content().bytes(new byte[] {5}));
  }

  @Test
  void a_track_the_caller_may_not_see_is_404_even_if_they_send_a_tag() throws Exception {
    signIn();
    when(artworkService.get(42L, 7L))
        .thenThrow(new NotFoundException(ErrorCode.TRACK_NOT_FOUND, "no"));

    mvc.perform(get("/tracks/42/artwork").header("If-None-Match", "*"))
        .andExpect(status().isNotFound());
  }
}
