package org.hib6498.audio_streaming.playlist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.hib6498.audio_streaming.api.ApiPaths;
import org.hib6498.audio_streaming.api.PageParams;
import org.hib6498.audio_streaming.api.PageResponse;
import org.hib6498.audio_streaming.exceptions.ApiException;
import org.hib6498.audio_streaming.exceptions.ErrorCode;
import org.hib6498.audio_streaming.playlist.dtos.PlaylistResponse;
import org.hib6498.audio_streaming.track.TrackEntity;
import org.hib6498.audio_streaming.track.TrackQueryService;
import org.hib6498.audio_streaming.track.dtos.TrackResponse;
import org.hib6498.audio_streaming.user.UserInfoEntity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

@ExtendWith(MockitoExtension.class)
class PlaylistQueryServiceTest {

  private static final Instant CREATED = Instant.parse("2026-12-01T10:15:30Z");
  private static final Sort NEWEST_FIRST =
      Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("playlistId"));

  @Mock PlaylistRepository playlistRepository;
  @Mock PlaylistTrackRepository playlistTrackRepository;
  @Mock TrackQueryService trackQueryService;

  PlaylistQueryService service;

  @BeforeEach
  void setUp() {
    service =
        new PlaylistQueryService(
            playlistRepository,
            playlistTrackRepository,
            trackQueryService,
            new PlaylistResponseMapper(new ApiPaths("/api/v1")));
  }

  private static PlaylistEntity playlist(long id) {
    return new PlaylistEntity()
        .setPlaylistId(id)
        .setTitle("Playlist " + id)
        .setCreatedAt(Timestamp.from(CREATED))
        .setUserInfo(new UserInfoEntity().setUserId(7L).setDisplayName("Ada"));
  }

  // ---------------------------------------------------------------- lists

  @Test
  void the_public_list_is_newest_first_with_the_id_as_tie_breaker() {
    when(playlistRepository.findAll(any(Pageable.class))).thenReturn(new PageImpl<>(List.of()));

    service.list(new PageParams(2, 5));

    ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
    verify(playlistRepository).findAll(captor.capture());
    assertThat(captor.getValue().getPageNumber()).isEqualTo(2);
    assertThat(captor.getValue().getPageSize()).isEqualTo(5);
    assertThat(captor.getValue().getSort()).isEqualTo(NEWEST_FIRST);
  }

  @Test
  void the_list_keeps_the_envelope_and_maps_every_playlist() {
    Page<PlaylistEntity> page =
        new PageImpl<>(List.of(playlist(6), playlist(5)), PageRequest.of(0, 2), 5);
    when(playlistRepository.findAll(any(Pageable.class))).thenReturn(page);

    PageResponse<PlaylistResponse> response = service.list(new PageParams(0, 2));

    assertThat(response.totalItems()).isEqualTo(5);
    assertThat(response.totalPages()).isEqualTo(3);
    assertThat(response.items()).extracting(PlaylistResponse::playlistId).containsExactly(6L, 5L);
    assertThat(response.items().get(0).artworkUrl()).isEqualTo("/api/v1/playlists/6/artwork");
  }

  @Test
  void a_users_playlists_are_filtered_by_owner_and_ordered_the_same_way() {
    when(playlistRepository.findByUserInfo_UserId(any(), any(Pageable.class)))
        .thenReturn(new PageImpl<>(List.of(playlist(5))));

    PageResponse<PlaylistResponse> response = service.listOfUser(7L, new PageParams(0, 20));

    ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
    verify(playlistRepository).findByUserInfo_UserId(eq(7L), captor.capture());
    assertThat(captor.getValue().getSort()).isEqualTo(NEWEST_FIRST);
    assertThat(response.items()).hasSize(1);
  }

  // ---------------------------------------------------------------- one playlist

  @Test
  void a_playlist_is_returned_as_metadata() {
    when(playlistRepository.findById(5L)).thenReturn(Optional.of(playlist(5)));

    PlaylistResponse response = service.get(5L);

    assertThat(response.playlistId()).isEqualTo(5L);
    assertThat(response.owner().displayName()).isEqualTo("Ada");
  }

  @Test
  void a_missing_playlist_is_404_playlist_not_found() {
    when(playlistRepository.findById(5L)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.get(5L))
        .isInstanceOfSatisfying(
            ApiException.class,
            e -> assertThat(e.getCode()).isEqualTo(ErrorCode.PLAYLIST_NOT_FOUND));
    assertThatThrownBy(() -> service.find(5L))
        .isInstanceOfSatisfying(
            ApiException.class,
            e -> assertThat(e.getCode()).isEqualTo(ErrorCode.PLAYLIST_NOT_FOUND));
  }

  // ---------------------------------------------------------------- a playlist's tracks

  @Test
  void the_tracks_come_from_the_playlist_query_in_its_own_order_with_no_extra_sort() {
    Page<TrackEntity> tracks = new PageImpl<>(List.of(new TrackEntity().setTrackId(10L)));
    PageResponse<TrackResponse> mapped = new PageResponse<>(List.of(), 1, 10, 1, 1);
    when(playlistRepository.existsById(5L)).thenReturn(true);
    when(playlistTrackRepository.findReadyTracks(5L, PageRequest.of(1, 10, Sort.unsorted())))
        .thenReturn(tracks);
    when(trackQueryService.toPage(tracks, null)).thenReturn(mapped);

    PageResponse<TrackResponse> response = service.tracks(5L, new PageParams(1, 10));

    assertThat(response).isSameAs(mapped);
    verify(trackQueryService).toPage(tracks, null);
  }

  @Test
  void the_tracks_of_a_missing_playlist_are_404_and_nothing_else_is_queried() {
    when(playlistRepository.existsById(5L)).thenReturn(false);

    assertThatThrownBy(() -> service.tracks(5L, new PageParams(0, 20)))
        .isInstanceOfSatisfying(
            ApiException.class,
            e -> assertThat(e.getCode()).isEqualTo(ErrorCode.PLAYLIST_NOT_FOUND));

    verifyNoInteractions(playlistTrackRepository, trackQueryService);
  }
}
