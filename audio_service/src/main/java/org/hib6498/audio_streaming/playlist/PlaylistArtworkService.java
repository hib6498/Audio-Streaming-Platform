package org.hib6498.audio_streaming.playlist;

import org.hib6498.audio_streaming.store.StorageService;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** v1 has no way to set playlist artwork, so this is the default image for every new playlist. */
@Service
public class PlaylistArtworkService {
  private static final Resource DEFAULT_ARTWORK = new ClassPathResource("static/playlist-nobg.png");

  public record Artwork(Resource resource, MediaType contentType) {}

  private final PlaylistQueryService playlistQueryService;
  private final StorageService storageService;

  public PlaylistArtworkService(
      PlaylistQueryService playlistQueryService, StorageService storageService) {
    this.playlistQueryService = playlistQueryService;
    this.storageService = storageService;
  }

  @Transactional(readOnly = true)
  public Artwork get(Long playlistId) {
    PlaylistEntity playlist = playlistQueryService.find(playlistId);
    if (playlist.getCoverArt() == null) {
      return new Artwork(DEFAULT_ARTWORK, MediaType.IMAGE_PNG);
    }
    // Only rows from before the contract can have a file here, and those were always JPEG.
    return new Artwork(storageService.loadAsResource(playlist.getCoverArt()), MediaType.IMAGE_JPEG);
  }
}
