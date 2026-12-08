package org.hib6498.audio_streaming.browse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import org.hib6498.audio_streaming.api.PageParams;
import org.hib6498.audio_streaming.api.PageResponse;
import org.hib6498.audio_streaming.exceptions.ApiException;
import org.hib6498.audio_streaming.exceptions.ErrorCode;
import org.hib6498.audio_streaming.exceptions.NotFoundException;
import org.hib6498.audio_streaming.playlist.PlaylistQueryService;
import org.hib6498.audio_streaming.playlist.dtos.PlaylistResponse;
import org.hib6498.audio_streaming.track.TrackQueryService;
import org.hib6498.audio_streaming.track.dtos.TrackResponse;
import org.hib6498.audio_streaming.user.UserRef;
import org.hib6498.audio_streaming.user.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

@ExtendWith(MockitoExtension.class)
class BrowseServiceTest {

  private static final UserRef ADA = new UserRef(7L, "Ada", "/api/v1/users/7/avatar");
  private static final UserRef BO = new UserRef(9L, "Bo", "/api/v1/users/9/avatar");

  @Mock BrowseQueries queries;
  @Mock UserService userService;
  @Mock TrackQueryService trackQueryService;
  @Mock PlaylistQueryService playlistQueryService;

  BrowseService service;

  @BeforeEach
  void setUp() {
    service = new BrowseService(queries, userService, trackQueryService, playlistQueryService);
  }

  private static NotFoundException userNotFound() {
    return new NotFoundException(ErrorCode.USER_NOT_FOUND, "The user was not found.");
  }

  // ---------------------------------------------------------------- artists

  @Test
  void artists_are_the_queried_ids_shown_through_the_user_module_in_the_same_order() {
    when(queries.artistIds(any(Pageable.class)))
        .thenReturn(new PageImpl<>(List.of(9L, 7L), PageRequest.of(1, 5), 7));
    when(userService.refs(List.of(9L, 7L))).thenReturn(Map.of(7L, ADA, 9L, BO));

    PageResponse<UserRef> response = service.artists(new PageParams(1, 5));

    ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
    verify(queries).artistIds(captor.capture());
    assertThat(captor.getValue().getPageNumber()).isEqualTo(1);
    assertThat(captor.getValue().getPageSize()).isEqualTo(5);
    assertThat(response.totalItems()).isEqualTo(7);
    assertThat(response.items()).containsExactly(BO, ADA);
  }

  // ---------------------------------------------------------------- a user's tracks and playlists

  @Test
  void a_known_users_tracks_come_from_the_track_service() {
    PageResponse<TrackResponse> tracks = new PageResponse<>(List.of(), 0, 20, 0, 0);
    when(trackQueryService.listByArtist(7L, new PageParams(0, 20))).thenReturn(tracks);

    assertThat(service.tracksOf(7L, new PageParams(0, 20))).isSameAs(tracks);
    verify(userService).requireExists(7L);
  }

  @Test
  void a_known_users_playlists_come_from_the_playlist_service() {
    PageResponse<PlaylistResponse> playlists = new PageResponse<>(List.of(), 0, 20, 0, 0);
    when(playlistQueryService.listOfUser(7L, new PageParams(0, 20))).thenReturn(playlists);

    assertThat(service.playlistsOf(7L, new PageParams(0, 20))).isSameAs(playlists);
    verify(userService).requireExists(7L);
  }

  @Test
  void an_unknown_user_is_404_user_not_found_and_nothing_is_listed() {
    doThrow(userNotFound()).when(userService).requireExists(7L);

    assertThatThrownBy(() -> service.tracksOf(7L, new PageParams(0, 20)))
        .isInstanceOfSatisfying(
            ApiException.class, e -> assertThat(e.getCode()).isEqualTo(ErrorCode.USER_NOT_FOUND));
    assertThatThrownBy(() -> service.playlistsOf(7L, new PageParams(0, 20)))
        .isInstanceOfSatisfying(
            ApiException.class, e -> assertThat(e.getCode()).isEqualTo(ErrorCode.USER_NOT_FOUND));

    verifyNoInteractions(trackQueryService, playlistQueryService);
  }

  // ---------------------------------------------------------------- the tracks of a playlist

  @Test
  void the_tracks_of_a_playlist_are_the_queried_ids_shown_by_the_track_service_anonymously() {
    PageImpl<Long> ids = new PageImpl<>(List.of(10L), PageRequest.of(1, 10), 11);
    PageResponse<TrackResponse> mapped = new PageResponse<>(List.of(), 1, 10, 11, 2);
    when(queries.readyTrackIdsOfPlaylist(any(), any(Pageable.class))).thenReturn(ids);
    when(trackQueryService.byIds(ids, null)).thenReturn(mapped);

    PageResponse<TrackResponse> response = service.playlistTracks(5L, new PageParams(1, 10));

    ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
    verify(queries).readyTrackIdsOfPlaylist(org.mockito.ArgumentMatchers.eq(5L), captor.capture());
    // The query orders itself (oldest entry first): the page must not add a sort of its own.
    assertThat(captor.getValue().getSort().isSorted()).isFalse();
    assertThat(response).isSameAs(mapped);
    verify(playlistQueryService).requireExists(5L);
  }

  @Test
  void the_tracks_of_a_missing_playlist_are_404_and_nothing_else_is_queried() {
    doThrow(new NotFoundException(ErrorCode.PLAYLIST_NOT_FOUND, "The playlist was not found."))
        .when(playlistQueryService)
        .requireExists(5L);

    assertThatThrownBy(() -> service.playlistTracks(5L, new PageParams(0, 20)))
        .isInstanceOfSatisfying(
            ApiException.class,
            e -> assertThat(e.getCode()).isEqualTo(ErrorCode.PLAYLIST_NOT_FOUND));

    verifyNoInteractions(queries, trackQueryService);
  }
}
