package org.hib6498.audio_streaming.playlist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasKey;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.hib6498.audio_streaming.api.ApiPaths;
import org.hib6498.audio_streaming.configs.JacksonConfig;
import org.hib6498.audio_streaming.exceptions.ApiException;
import org.hib6498.audio_streaming.exceptions.ApiExceptionHandler;
import org.hib6498.audio_streaming.exceptions.ApiExceptionHandler.FieldIssue;
import org.hib6498.audio_streaming.exceptions.ErrorCode;
import org.hib6498.audio_streaming.exceptions.ForbiddenException;
import org.hib6498.audio_streaming.exceptions.NotFoundException;
import org.hib6498.audio_streaming.exceptions.ValidationFailedException;
import org.hib6498.audio_streaming.playlist.dtos.CreatePlaylistRequest;
import org.hib6498.audio_streaming.playlist.dtos.PatchPlaylistRequest;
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

/**
 * The HTTP side of the playlist write endpoints. The services are mocked and there is no Spring
 * context. Who may call what (401 without a token) is covered by SecurityRulesTest; ownership and
 * validation by PlaylistServiceTest.
 */
class PlaylistCommandControllerTest {

  private static final Instant CREATED = Instant.parse("2026-12-01T10:15:30Z");

  private final PlaylistService playlistService = mock(PlaylistService.class);
  private final UserService userService = mock(UserService.class);
  private final PlaylistRepository playlistRepository = mock(PlaylistRepository.class);
  private static final UserRef ADA = new UserRef(7L, "Ada", "/api/v1/users/7/avatar");

  private final AuthenticatedUser caller = new AuthenticatedUser(7L);

  private MockMvc mvc;

  @BeforeEach
  void setUp() {
    Jackson2ObjectMapperBuilder builder = Jackson2ObjectMapperBuilder.json();
    new JacksonConfig().apiJsonCustomizer().customize(builder);
    ObjectMapper mapper = builder.build();

    PlaylistResponseMapper responseMapper = new PlaylistResponseMapper(new ApiPaths("/api/v1"));
    when(userService.refs(Set.of(7L))).thenReturn(Map.of(7L, ADA));
    PlaylistQueryService queryService =
        new PlaylistQueryService(playlistRepository, responseMapper, userService);

    mvc =
        MockMvcBuilders.standaloneSetup(
                new PlaylistCommandController(playlistService, queryService, userService))
            .setControllerAdvice(new ApiExceptionHandler())
            .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
            .setMessageConverters(new MappingJackson2HttpMessageConverter(mapper))
            .build();

    SecurityContextHolder.getContext()
        .setAuthentication(new UsernamePasswordAuthenticationToken(caller, "", List.of()));
  }

  @AfterEach
  void tearDown() {
    SecurityContextHolder.clearContext();
  }

  private PlaylistEntity playlist(String title, String description) {
    return new PlaylistEntity()
        .setPlaylistId(5L)
        .setTitle(title)
        .setDescription(description)
        .setCreatedAt(Timestamp.from(CREATED))
        .setOwnerId(7L);
  }

  private static NotFoundException playlistNotFound() {
    return new NotFoundException(ErrorCode.PLAYLIST_NOT_FOUND, "The playlist was not found.");
  }

  // ---------------------------------------------------------------- POST /playlists

  @Test
  void creating_is_201_with_a_location_and_the_new_playlist() throws Exception {
    when(userService.ensureKnown(7L)).thenReturn(ADA);
    when(playlistService.create(eq(7L), any())).thenReturn(5L);
    when(playlistRepository.findById(5L))
        .thenReturn(Optional.of(playlist("Road trip", "Long drives")));

    mvc.perform(
            post("/playlists")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"Road trip\",\"description\":\"Long drives\"}"))
        .andExpect(status().isCreated())
        .andExpect(header().string("Location", "/playlists/5"))
        .andExpect(jsonPath("$.playlistId").value(5))
        .andExpect(jsonPath("$.title").value("Road trip"))
        .andExpect(jsonPath("$.description").value("Long drives"))
        .andExpect(jsonPath("$.createdAt").value("2026-12-01T10:15:30Z"))
        .andExpect(jsonPath("$.artworkUrl").value("/api/v1/playlists/5/artwork"))
        .andExpect(jsonPath("$.owner.userId").value(7))
        .andExpect(jsonPath("$.owner.displayName").value("Ada"))
        .andExpect(jsonPath("$.owner.avatarUrl").value("/api/v1/users/7/avatar"));

    ArgumentCaptor<CreatePlaylistRequest> request =
        ArgumentCaptor.forClass(CreatePlaylistRequest.class);
    verify(playlistService).create(eq(7L), request.capture());
    assertThat(request.getValue().title()).isEqualTo("Road trip");
    assertThat(request.getValue().description()).isEqualTo("Long drives");
  }

  @Test
  void an_invalid_playlist_is_422_with_the_list_of_problems() throws Exception {
    when(userService.ensureKnown(7L)).thenReturn(ADA);
    doThrow(
            new ValidationFailedException(List.of(new FieldIssue("title", "must not be blank")))).when(playlistService).create(any(), any());

    mvc.perform(
            post("/playlists").contentType(MediaType.APPLICATION_JSON).content("{\"title\":\" \"}"))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
        .andExpect(jsonPath("$.errors[0].field").value("title"));
  }

  @Test
  void a_body_that_is_not_json_is_400_and_reaches_no_service() throws Exception {
    mvc.perform(post("/playlists").contentType(MediaType.APPLICATION_JSON).content("{nope"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));

    verifyNoInteractions(playlistService);
  }

  // ---------------------------------------------------------------- PATCH /playlists/{id}

  @Test
  void updating_is_200_with_the_whole_playlist() throws Exception {
    when(playlistRepository.findById(5L)).thenReturn(Optional.of(playlist("Night drive", null)));

    mvc.perform(
            patch("/playlists/5")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"Night drive\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.title").value("Night drive"))
        .andExpect(jsonPath("$", hasKey("description")))
        .andExpect(jsonPath("$.description").doesNotExist());
  }

  @Test
  void a_field_that_is_absent_and_one_that_is_null_reach_the_service_differently()
      throws Exception {
    when(playlistRepository.findById(5L)).thenReturn(Optional.of(playlist("Road trip", null)));

    mvc.perform(
            patch("/playlists/5")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"description\":null}"))
        .andExpect(status().isOk());

    ArgumentCaptor<PatchPlaylistRequest> patch =
        ArgumentCaptor.forClass(PatchPlaylistRequest.class);
    verify(playlistService).update(eq(5L), eq(7L), patch.capture());
    assertThat(patch.getValue().hasDescription()).isTrue();
    assertThat(patch.getValue().description()).isNull();
    assertThat(patch.getValue().hasTitle()).isFalse();
  }

  @Test
  void a_playlist_that_is_not_yours_is_403_on_update() throws Exception {
    doThrow(new ForbiddenException("You do not own this playlist")).when(playlistService).update(any(), any(), any());

    mvc.perform(
            patch("/playlists/5")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"x\"}"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("FORBIDDEN"));
  }

  @Test
  void an_update_that_fails_validation_is_422() throws Exception {
    doThrow(new ValidationFailedException(List.of(new FieldIssue("body", "empty")))).when(playlistService).update(any(), any(), any());

    mvc.perform(patch("/playlists/5").contentType(MediaType.APPLICATION_JSON).content("{}"))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
  }

  @Test
  void updating_a_missing_playlist_is_404() throws Exception {
    doThrow(playlistNotFound()).when(playlistService).update(any(), any(), any());

    mvc.perform(
            patch("/playlists/5")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"x\"}"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("PLAYLIST_NOT_FOUND"));
  }

  // ---------------------------------------------------------------- DELETE /playlists/{id}

  @Test
  void deleting_is_204_with_no_body() throws Exception {
    mvc.perform(delete("/playlists/5"))
        .andExpect(status().isNoContent())
        .andExpect(content().string(""));

    verify(playlistService).delete(5L, 7L);
  }

  @Test
  void deleting_twice_is_404_the_second_time() throws Exception {
    doThrow(playlistNotFound()).when(playlistService).delete(5L, 7L);

    mvc.perform(delete("/playlists/5"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("PLAYLIST_NOT_FOUND"));
  }

  @Test
  void deleting_a_playlist_that_is_not_yours_is_403() throws Exception {
    doThrow(new ForbiddenException("You do not own this playlist"))
        .when(playlistService)
        .delete(5L, 7L);

    mvc.perform(delete("/playlists/5")).andExpect(status().isForbidden());
  }

  // ---------------------------------------------------------------- PUT/DELETE .../tracks/{id}

  @Test
  void adding_a_track_is_204_with_no_body() throws Exception {
    mvc.perform(put("/playlists/5/tracks/10"))
        .andExpect(status().isNoContent())
        .andExpect(content().string(""));

    verify(playlistService).addTrack(5L, 10L, 7L);
  }

  @Test
  void adding_a_track_that_is_not_ready_is_409() throws Exception {
    doThrow(new ApiException(ErrorCode.TRACK_NOT_READY, "not ready"))
        .when(playlistService)
        .addTrack(5L, 10L, 7L);

    mvc.perform(put("/playlists/5/tracks/10"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("TRACK_NOT_READY"));
  }

  @Test
  void adding_a_track_that_does_not_exist_is_404_track_not_found() throws Exception {
    doThrow(new NotFoundException(ErrorCode.TRACK_NOT_FOUND, "missing"))
        .when(playlistService)
        .addTrack(5L, 10L, 7L);

    mvc.perform(put("/playlists/5/tracks/10"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("TRACK_NOT_FOUND"));
  }

  @Test
  void adding_to_a_playlist_that_is_not_yours_is_403() throws Exception {
    doThrow(new ForbiddenException("You do not own this playlist"))
        .when(playlistService)
        .addTrack(5L, 10L, 7L);

    mvc.perform(put("/playlists/5/tracks/10")).andExpect(status().isForbidden());
  }

  @Test
  void removing_a_track_is_204_with_no_body() throws Exception {
    mvc.perform(delete("/playlists/5/tracks/10"))
        .andExpect(status().isNoContent())
        .andExpect(content().string(""));

    verify(playlistService).removeTrack(5L, 10L, 7L);
  }

  @Test
  void removing_from_a_missing_playlist_is_404() throws Exception {
    doThrow(playlistNotFound()).when(playlistService).removeTrack(5L, 10L, 7L);

    mvc.perform(delete("/playlists/5/tracks/10"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("PLAYLIST_NOT_FOUND"));
  }
}
