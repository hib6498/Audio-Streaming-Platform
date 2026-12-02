package org.hib6498.audio_streaming.playlist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import java.util.Optional;
import org.hib6498.audio_streaming.exceptions.ErrorCode;
import org.hib6498.audio_streaming.exceptions.ForbiddenException;
import org.hib6498.audio_streaming.exceptions.NotFoundException;
import org.hib6498.audio_streaming.track.TrackEntity;
import org.hib6498.audio_streaming.user.UserInfoEntity;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * playlist errors follow the contract. Not owning a playlist is 403 (it was 401), and a missing
 * playlist carries PLAYLIST_NOT_FOUND.
 */
@ExtendWith(MockitoExtension.class)
class PlaylistServiceErrorsTest {

  @Mock PlaylistRepository playlistRepository;
  @Mock PlaylistTrackRepository playlistTrackRepository;
  @InjectMocks PlaylistService service;

  private static PlaylistEntity playlistOwnedBy(long ownerId) {
    return new PlaylistEntity()
        .setPlaylistId(5L)
        .setUserInfo(new UserInfoEntity().setUserId(ownerId));
  }

  private static TrackEntity track() {
    return new TrackEntity().setTrackId(10L);
  }

  @Test
  void adding_to_a_playlist_that_is_not_yours_is_forbidden() {
    when(playlistRepository.findByIdWithTracks(5L)).thenReturn(Optional.of(playlistOwnedBy(1L)));

    assertThatThrownBy(() -> service.addTrackToPlaylist(track(), 5L, 2L))
        .isInstanceOf(ForbiddenException.class)
        .hasMessage("You do not own this playlist");
  }

  @Test
  void removing_from_a_playlist_that_is_not_yours_is_forbidden() {
    when(playlistRepository.findById(5L)).thenReturn(Optional.of(playlistOwnedBy(1L)));

    assertThatThrownBy(() -> service.removeTrackFromPlaylist(track(), 5L, 2L))
        .isInstanceOf(ForbiddenException.class);
  }

  @Test
  void a_missing_playlist_carries_its_own_code_everywhere() {
    when(playlistRepository.findById(5L)).thenReturn(Optional.empty());
    when(playlistRepository.findByIdWithTracks(5L)).thenReturn(Optional.empty());

    assertThat(codeOf(() -> service.getPlaylist(5L))).isEqualTo(ErrorCode.PLAYLIST_NOT_FOUND);
    assertThat(codeOf(() -> service.getFullPlaylist(5L))).isEqualTo(ErrorCode.PLAYLIST_NOT_FOUND);
    assertThat(codeOf(() -> service.addTrackToPlaylist(track(), 5L, 1L)))
        .isEqualTo(ErrorCode.PLAYLIST_NOT_FOUND);
    assertThat(codeOf(() -> service.removeTrackFromPlaylist(track(), 5L, 1L)))
        .isEqualTo(ErrorCode.PLAYLIST_NOT_FOUND);
  }

  private static ErrorCode codeOf(Runnable call) {
    try {
      call.run();
    } catch (NotFoundException e) {
      return e.getCode();
    }
    throw new AssertionError("expected a NotFoundException");
  }
}
