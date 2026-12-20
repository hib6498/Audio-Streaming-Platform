package org.hib6498.audio_streaming.playlist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import org.hib6498.audio_streaming.exceptions.ApiException;
import org.hib6498.audio_streaming.exceptions.ErrorCode;
import org.hib6498.audio_streaming.exceptions.NotFoundException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;

@ExtendWith(MockitoExtension.class)
class PlaylistArtworkServiceTest {

  @Mock PlaylistQueryService playlistQueryService;

  @Test
  void every_playlist_gets_the_default_image() {
    when(playlistQueryService.find(5L)).thenReturn(new PlaylistEntity().setPlaylistId(5L));

    PlaylistArtworkService.Artwork artwork =
        new PlaylistArtworkService(playlistQueryService).get(5L);

    assertThat(artwork.contentType()).isEqualTo(MediaType.IMAGE_PNG);
    assertThat(artwork.resource().exists()).isTrue();
  }

  @Test
  void a_missing_playlist_is_404_playlist_not_found() {
    when(playlistQueryService.find(5L))
        .thenThrow(new NotFoundException(ErrorCode.PLAYLIST_NOT_FOUND, "missing"));

    assertThatThrownBy(() -> new PlaylistArtworkService(playlistQueryService).get(5L))
        .isInstanceOfSatisfying(
            ApiException.class,
            e -> assertThat(e.getCode()).isEqualTo(ErrorCode.PLAYLIST_NOT_FOUND));
  }
}
