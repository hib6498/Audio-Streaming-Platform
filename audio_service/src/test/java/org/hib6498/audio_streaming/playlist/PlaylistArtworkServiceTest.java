package org.hib6498.audio_streaming.playlist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import org.hib6498.audio_streaming.exceptions.ApiException;
import org.hib6498.audio_streaming.exceptions.ErrorCode;
import org.hib6498.audio_streaming.exceptions.NotFoundException;
import org.hib6498.audio_streaming.store.StorageService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;

@ExtendWith(MockitoExtension.class)
class PlaylistArtworkServiceTest {

  @Mock PlaylistQueryService playlistQueryService;
  @Mock StorageService storageService;

  @Test
  void a_playlist_without_artwork_gets_the_default_image_and_never_touches_storage() {
    when(playlistQueryService.find(5L)).thenReturn(new PlaylistEntity().setPlaylistId(5L));

    PlaylistArtworkService.Artwork artwork =
        new PlaylistArtworkService(playlistQueryService, storageService).get(5L);

    assertThat(artwork.contentType()).isEqualTo(MediaType.IMAGE_PNG);
    assertThat(artwork.resource().exists()).isTrue();
    verifyNoInteractions(storageService);
  }

  @Test
  void a_stored_file_from_before_the_contract_is_served_as_jpeg() {
    Resource stored = new ByteArrayResource(new byte[] {1});
    when(playlistQueryService.find(5L))
        .thenReturn(new PlaylistEntity().setPlaylistId(5L).setCoverArt("old.jpg"));
    when(storageService.loadAsResource("old.jpg")).thenReturn(stored);

    PlaylistArtworkService.Artwork artwork =
        new PlaylistArtworkService(playlistQueryService, storageService).get(5L);

    assertThat(artwork.contentType()).isEqualTo(MediaType.IMAGE_JPEG);
    assertThat(artwork.resource()).isSameAs(stored);
  }

  @Test
  void a_missing_playlist_is_404_playlist_not_found() {
    when(playlistQueryService.find(5L))
        .thenThrow(new NotFoundException(ErrorCode.PLAYLIST_NOT_FOUND, "missing"));

    assertThatThrownBy(
            () -> new PlaylistArtworkService(playlistQueryService, storageService).get(5L))
        .isInstanceOfSatisfying(
            ApiException.class,
            e -> assertThat(e.getCode()).isEqualTo(ErrorCode.PLAYLIST_NOT_FOUND));
  }
}
