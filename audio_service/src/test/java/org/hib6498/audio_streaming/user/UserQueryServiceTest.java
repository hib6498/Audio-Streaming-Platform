package org.hib6498.audio_streaming.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import org.hib6498.audio_streaming.api.ApiPaths;
import org.hib6498.audio_streaming.api.PageParams;
import org.hib6498.audio_streaming.api.PageResponse;
import org.hib6498.audio_streaming.exceptions.ApiException;
import org.hib6498.audio_streaming.exceptions.ErrorCode;
import org.hib6498.audio_streaming.playlist.PlaylistQueryService;
import org.hib6498.audio_streaming.playlist.dtos.PlaylistResponse;
import org.hib6498.audio_streaming.track.TrackQueryService;
import org.hib6498.audio_streaming.track.dtos.TrackResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

@ExtendWith(MockitoExtension.class)
class UserQueryServiceTest {

  @Mock UserInfoRepository userInfoRepository;
  @Mock TrackQueryService trackQueryService;
  @Mock PlaylistQueryService playlistQueryService;

  UserQueryService service;

  @BeforeEach
  void setUp() {
    service =
        new UserQueryService(
            userInfoRepository, trackQueryService, playlistQueryService, new ApiPaths("/api/v1"));
  }

  @Test
  void artists_are_ordered_by_display_name_then_id_and_leave_out_the_username() {
    UserInfoEntity ada =
        new UserInfoEntity().setUserId(7L).setUsername("ada77").setDisplayName("Ada");
    when(userInfoRepository.findArtistsOfReadyTracks(any(Pageable.class)))
        .thenReturn(new PageImpl<>(List.of(ada), PageRequest.of(1, 5), 6));

    PageResponse<UserRef> response = service.artists(new PageParams(1, 5));

    ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
    verify(userInfoRepository).findArtistsOfReadyTracks(captor.capture());
    assertThat(captor.getValue().getPageNumber()).isEqualTo(1);
    assertThat(captor.getValue().getPageSize()).isEqualTo(5);
    assertThat(captor.getValue().getSort())
        .isEqualTo(Sort.by(Sort.Order.asc("displayName"), Sort.Order.asc("userId")));
    assertThat(response.totalItems()).isEqualTo(6);
    assertThat(response.items()).containsExactly(new UserRef(7L, "Ada", "/api/v1/users/7/avatar"));
  }

  @Test
  void a_known_users_tracks_come_from_the_track_service() {
    PageResponse<TrackResponse> tracks = new PageResponse<>(List.of(), 0, 20, 0, 0);
    when(userInfoRepository.existsById(7L)).thenReturn(true);
    when(trackQueryService.listByArtist(7L, new PageParams(0, 20))).thenReturn(tracks);

    assertThat(service.tracksOf(7L, new PageParams(0, 20))).isSameAs(tracks);
  }

  @Test
  void a_known_users_playlists_come_from_the_playlist_service() {
    PageResponse<PlaylistResponse> playlists = new PageResponse<>(List.of(), 0, 20, 0, 0);
    when(userInfoRepository.existsById(7L)).thenReturn(true);
    when(playlistQueryService.listOfUser(7L, new PageParams(0, 20))).thenReturn(playlists);

    assertThat(service.playlistsOf(7L, new PageParams(0, 20))).isSameAs(playlists);
  }

  @Test
  void an_unknown_user_is_404_user_not_found_and_nothing_is_listed() {
    when(userInfoRepository.existsById(7L)).thenReturn(false);

    assertThatThrownBy(() -> service.tracksOf(7L, new PageParams(0, 20)))
        .isInstanceOfSatisfying(
            ApiException.class, e -> assertThat(e.getCode()).isEqualTo(ErrorCode.USER_NOT_FOUND));
    assertThatThrownBy(() -> service.playlistsOf(7L, new PageParams(0, 20)))
        .isInstanceOfSatisfying(
            ApiException.class, e -> assertThat(e.getCode()).isEqualTo(ErrorCode.USER_NOT_FOUND));

    verifyNoInteractions(trackQueryService, playlistQueryService);
  }
}
