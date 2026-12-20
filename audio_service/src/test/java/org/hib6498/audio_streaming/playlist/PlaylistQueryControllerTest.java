package org.hib6498.audio_streaming.playlist;

import static org.hamcrest.Matchers.hasKey;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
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
import org.hib6498.audio_streaming.user.UserRef;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.http.converter.ResourceHttpMessageConverter;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * The HTTP side of the public playlist endpoints. The services are mocked and there is no Spring
 * context. That these paths need no token is covered by SecurityRulesTest.
 */
class PlaylistQueryControllerTest {

  private static final Instant CREATED = Instant.parse("2026-12-01T10:15:30Z");
  private static final UserRef ADA = new UserRef(7L, "Ada", "/api/v1/users/7/avatar");

  private final PlaylistQueryService queryService = mock(PlaylistQueryService.class);
  private final PlaylistArtworkService artworkService = mock(PlaylistArtworkService.class);

  private MockMvc mvc;

  @BeforeEach
  void setUp() {
    Jackson2ObjectMapperBuilder builder = Jackson2ObjectMapperBuilder.json();
    new JacksonConfig().apiJsonCustomizer().customize(builder);
    ObjectMapper mapper = builder.build();

    mvc =
        MockMvcBuilders.standaloneSetup(new PlaylistQueryController(queryService, artworkService))
            .setControllerAdvice(new ApiExceptionHandler())
            .setMessageConverters(
                new ResourceHttpMessageConverter(), new MappingJackson2HttpMessageConverter(mapper))
            .build();
  }

  private static PlaylistResponse playlist(String description) {
    return new PlaylistResponse(
        5L, "Road trip", description, ADA, CREATED, "/api/v1/playlists/5/artwork");
  }

  private static NotFoundException playlistNotFound() {
    return new NotFoundException(ErrorCode.PLAYLIST_NOT_FOUND, "The playlist was not found.");
  }

  // ---------------------------------------------------------------- GET /playlists

  @Test
  void the_list_is_200_with_the_page_envelope_and_every_playlist_field() throws Exception {
    when(queryService.list(new PageParams(0, 20)))
        .thenReturn(new PageResponse<>(List.of(playlist("Long drives")), 0, 20, 1, 1));

    mvc.perform(get("/playlists"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.page").value(0))
        .andExpect(jsonPath("$.size").value(20))
        .andExpect(jsonPath("$.totalItems").value(1))
        .andExpect(jsonPath("$.totalPages").value(1))
        .andExpect(jsonPath("$.items[0].playlistId").value(5))
        .andExpect(jsonPath("$.items[0].title").value("Road trip"))
        .andExpect(jsonPath("$.items[0].description").value("Long drives"))
        .andExpect(jsonPath("$.items[0].createdAt").value("2026-12-01T10:15:30Z"))
        .andExpect(jsonPath("$.items[0].artworkUrl").value("/api/v1/playlists/5/artwork"))
        .andExpect(jsonPath("$.items[0].owner.userId").value(7))
        .andExpect(jsonPath("$.items[0].owner.displayName").value("Ada"))
        .andExpect(jsonPath("$.items[0].owner.avatarUrl").value("/api/v1/users/7/avatar"));
  }

  @Test
  void page_and_size_are_passed_on_and_a_large_size_is_clamped_to_100() throws Exception {
    when(queryService.list(any())).thenReturn(new PageResponse<>(List.of(), 2, 100, 0, 0));

    mvc.perform(get("/playlists?page=2&size=1000")).andExpect(status().isOk());

    verify(queryService).list(new PageParams(2, 100));
  }

  @Test
  void a_bad_page_or_size_is_400_malformed_request() throws Exception {
    mvc.perform(get("/playlists?page=-1"))
        .andExpect(status().isBadRequest())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
        .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
    mvc.perform(get("/playlists?size=0"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
    mvc.perform(get("/playlists?size=many"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));

    verifyNoInteractions(queryService);
  }

  // ---------------------------------------------------------------- GET /playlists/{id}

  @Test
  void one_playlist_is_200_and_a_missing_description_is_present_as_null() throws Exception {
    when(queryService.get(5L)).thenReturn(playlist(null));

    mvc.perform(get("/playlists/5"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.playlistId").value(5))
        .andExpect(jsonPath("$", hasKey("description")))
        .andExpect(jsonPath("$.description").doesNotExist());
  }

  @Test
  void a_missing_playlist_is_404_with_its_own_code() throws Exception {
    when(queryService.get(5L)).thenThrow(playlistNotFound());

    mvc.perform(get("/playlists/5"))
        .andExpect(status().isNotFound())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
        .andExpect(jsonPath("$.code").value("PLAYLIST_NOT_FOUND"));
  }

  @Test
  void a_playlist_id_that_is_not_a_number_is_400() throws Exception {
    mvc.perform(get("/playlists/abc"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
  }

  // ---------------------------------------------------------------- GET /playlists/{id}/artwork

  @Test
  void the_artwork_is_the_image_with_its_content_type() throws Exception {
    when(artworkService.get(5L))
        .thenReturn(
            new PlaylistArtworkService.Artwork(
                new ByteArrayResource(new byte[] {1, 2, 3}), MediaType.IMAGE_PNG));

    mvc.perform(get("/playlists/5/artwork"))
        .andExpect(status().isOk())
        .andExpect(content().contentType(MediaType.IMAGE_PNG))
        .andExpect(content().bytes(new byte[] {1, 2, 3}));
  }

  @Test
  void the_artwork_of_a_missing_playlist_is_404() throws Exception {
    when(artworkService.get(5L)).thenThrow(playlistNotFound());

    mvc.perform(get("/playlists/5/artwork"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("PLAYLIST_NOT_FOUND"));
  }

  @Test
  void the_playlist_artwork_has_a_tag_and_may_be_cached_by_everyone() throws Exception {
    when(artworkService.get(5L))
        .thenReturn(
            new PlaylistArtworkService.Artwork(
                new ByteArrayResource(new byte[] {1, 2, 3}), MediaType.IMAGE_PNG));

    mvc.perform(get("/playlists/5/artwork"))
        .andExpect(status().isOk())
        .andExpect(
            org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                .string("ETag", PlaylistArtworkService.ETAG))
        .andExpect(
            org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                .string("Cache-Control", org.hamcrest.Matchers.containsString("max-age=60")))
        .andExpect(
            org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                .string("Cache-Control", org.hamcrest.Matchers.containsString("public")));
  }

  @Test
  void a_request_that_already_has_the_playlist_artwork_gets_304_without_a_body() throws Exception {
    when(artworkService.get(5L))
        .thenReturn(
            new PlaylistArtworkService.Artwork(
                new ByteArrayResource(new byte[] {1, 2, 3}), MediaType.IMAGE_PNG));

    mvc.perform(get("/playlists/5/artwork").header("If-None-Match", PlaylistArtworkService.ETAG))
        .andExpect(status().isNotModified())
        .andExpect(content().bytes(new byte[0]));
  }

  @Test
  void a_missing_playlist_is_404_even_if_the_request_sends_a_tag() throws Exception {
    when(artworkService.get(5L)).thenThrow(playlistNotFound());

    mvc.perform(get("/playlists/5/artwork").header("If-None-Match", "*"))
        .andExpect(status().isNotFound());
  }
}
