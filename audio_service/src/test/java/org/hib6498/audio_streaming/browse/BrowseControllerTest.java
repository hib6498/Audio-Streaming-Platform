package org.hib6498.audio_streaming.browse;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.List;
import org.hib6498.audio_streaming.api.PageParams;
import org.hib6498.audio_streaming.api.PageResponse;
import org.hib6498.audio_streaming.configs.JacksonConfig;
import org.hib6498.audio_streaming.exceptions.ApiExceptionHandler;
import org.hib6498.audio_streaming.exceptions.ErrorCode;
import org.hib6498.audio_streaming.exceptions.NotFoundException;
import org.hib6498.audio_streaming.playlist.dtos.PlaylistResponse;
import org.hib6498.audio_streaming.track.domain.TrackStatus;
import org.hib6498.audio_streaming.track.dtos.TrackResponse;
import org.hib6498.audio_streaming.user.UserRef;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** The HTTP side of the public artist, user and playlist-track pages. The service is mocked. */
class BrowseControllerTest {

  private static final Instant CREATED = Instant.parse("2026-12-01T10:15:30Z");
  private static final UserRef ADA = new UserRef(7L, "Ada", "/api/v1/users/7/avatar");

  private final BrowseService service = mock(BrowseService.class);

  private MockMvc mvc;

  @BeforeEach
  void setUp() {
    Jackson2ObjectMapperBuilder builder = Jackson2ObjectMapperBuilder.json();
    new JacksonConfig().apiJsonCustomizer().customize(builder);
    ObjectMapper mapper = builder.build();

    mvc =
        MockMvcBuilders.standaloneSetup(new BrowseController(service))
            .setControllerAdvice(new ApiExceptionHandler())
            .setMessageConverters(new MappingJackson2HttpMessageConverter(mapper))
            .build();
  }

  private static NotFoundException userNotFound() {
    return new NotFoundException(ErrorCode.USER_NOT_FOUND, "The user was not found.");
  }

  // ---------------------------------------------------------------- GET /artists

  @Test
  void the_artists_are_a_page_of_user_refs_without_username_or_email() throws Exception {
    when(service.artists(new PageParams(0, 20)))
        .thenReturn(new PageResponse<>(List.of(ADA), 0, 20, 1, 1));

    mvc.perform(get("/artists"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.totalItems").value(1))
        .andExpect(jsonPath("$.items[0].userId").value(7))
        .andExpect(jsonPath("$.items[0].displayName").value("Ada"))
        .andExpect(jsonPath("$.items[0].avatarUrl").value("/api/v1/users/7/avatar"))
        .andExpect(jsonPath("$.items[0].username").doesNotExist())
        .andExpect(jsonPath("$.items[0].email").doesNotExist());
  }

  @Test
  void the_artists_take_page_and_size_and_clamp_the_size() throws Exception {
    when(service.artists(any())).thenReturn(new PageResponse<>(List.of(), 1, 100, 0, 0));

    mvc.perform(get("/artists?page=1&size=500")).andExpect(status().isOk());

    verify(service).artists(new PageParams(1, 100));
  }

  @Test
  void a_bad_page_is_400_before_the_service_is_called() throws Exception {
    mvc.perform(get("/artists?page=-1"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));

    verifyNoInteractions(service);
  }

  // ---------------------------------------------------------------- GET /users/{id}/tracks

  @Test
  void a_users_tracks_are_a_page_of_tracks() throws Exception {
    TrackResponse track =
        new TrackResponse(
            42L,
            "Night Drive",
            TrackStatus.READY,
            CREATED,
            ADA,
            List.of(),
            "/api/v1/tracks/42/artwork",
            null);
    when(service.tracksOf(7L, new PageParams(0, 20)))
        .thenReturn(new PageResponse<>(List.of(track), 0, 20, 1, 1));

    mvc.perform(get("/users/7/tracks"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items[0].trackId").value(42))
        .andExpect(jsonPath("$.items[0].owner.userId").value(7))
        .andExpect(jsonPath("$.items[0].status").value("READY"));
  }

  @Test
  void the_tracks_of_an_unknown_user_are_404_user_not_found() throws Exception {
    when(service.tracksOf(any(), any())).thenThrow(userNotFound());

    mvc.perform(get("/users/7/tracks"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("USER_NOT_FOUND"));
  }

  // ---------------------------------------------------------------- GET /users/{id}/playlists

  @Test
  void a_users_playlists_are_a_page_of_playlists() throws Exception {
    PlaylistResponse playlist =
        new PlaylistResponse(5L, "Road trip", null, ADA, CREATED, "/api/v1/playlists/5/artwork");
    when(service.playlistsOf(7L, new PageParams(0, 20)))
        .thenReturn(new PageResponse<>(List.of(playlist), 0, 20, 1, 1));

    mvc.perform(get("/users/7/playlists"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items[0].playlistId").value(5))
        .andExpect(jsonPath("$.items[0].owner.displayName").value("Ada"));
  }

  @Test
  void the_playlists_of_an_unknown_user_are_404_user_not_found() throws Exception {
    when(service.playlistsOf(any(), any())).thenThrow(userNotFound());

    mvc.perform(get("/users/7/playlists"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("USER_NOT_FOUND"));
  }

  // ---------------------------------------------------------------- GET /playlists/{id}/tracks

  @Test
  void the_tracks_of_a_playlist_are_a_page_of_the_contracts_track_type() throws Exception {
    TrackResponse track =
        new TrackResponse(
            10L,
            "Night Drive",
            TrackStatus.READY,
            CREATED,
            ADA,
            List.of(),
            "/api/v1/tracks/10/artwork",
            null);
    when(service.playlistTracks(5L, new PageParams(1, 10)))
        .thenReturn(new PageResponse<>(List.of(track), 1, 10, 11, 2));

    mvc.perform(get("/playlists/5/tracks?page=1&size=10"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.page").value(1))
        .andExpect(jsonPath("$.totalItems").value(11))
        .andExpect(jsonPath("$.items[0].trackId").value(10))
        .andExpect(jsonPath("$.items[0].status").value("READY"))
        .andExpect(jsonPath("$.items[0].owner.displayName").value("Ada"));
  }

  @Test
  void the_tracks_of_a_missing_playlist_are_404() throws Exception {
    when(service.playlistTracks(any(), any()))
        .thenThrow(
            new NotFoundException(ErrorCode.PLAYLIST_NOT_FOUND, "The playlist was not found."));

    mvc.perform(get("/playlists/5/tracks"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("PLAYLIST_NOT_FOUND"));
  }
}
