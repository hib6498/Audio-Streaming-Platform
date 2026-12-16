package org.hib6498.audio_streaming.playlist;

import org.hib6498.audio_streaming.utils.ImageCaching;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * v1 has no way to set playlist artwork, so this is the default image of every playlist. (When
 * playlist artwork is added, it goes through the object storage port like track artwork.)
 */
@Service
public class PlaylistArtworkService {
  private static final Resource DEFAULT_ARTWORK = new ClassPathResource("static/playlist-nobg.png");

  /** Change the name when the built-in image changes, so browsers fetch the new one. */
  public static final String ETAG = ImageCaching.etagOf("default:playlist-artwork:v1");

  public record Artwork(Resource resource, MediaType contentType) {}

  private final PlaylistQueryService playlistQueryService;

  public PlaylistArtworkService(PlaylistQueryService playlistQueryService) {
    this.playlistQueryService = playlistQueryService;
  }

  /** An unknown playlist is a 404, like every other playlist endpoint. */
  @Transactional(readOnly = true)
  public Artwork get(Long playlistId) {
    playlistQueryService.find(playlistId);
    return new Artwork(DEFAULT_ARTWORK, MediaType.IMAGE_PNG);
  }
}
