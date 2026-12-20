package org.hib6498.audio_streaming.playlist;

import org.hib6498.audio_streaming.playlist.domain.Playlist;

/**
 * The one place that translates between the stored playlist row and the domain's {@link Playlist}.
 */
final class PlaylistDomainMapper {
  private PlaylistDomainMapper() {}

  static Playlist toDomain(PlaylistEntity entity) {
    return Playlist.rehydrate(
        entity.getPlaylistId(), entity.getOwnerId(), entity.getTitle(), entity.getDescription());
  }

  /** A row for a playlist that has not been stored yet. */
  static PlaylistEntity toNewEntity(Playlist playlist) {
    return new PlaylistEntity().setOwnerId(playlist.ownerId());
  }

  /** Copies what a rule may have changed back onto the stored row. */
  static void writeBack(Playlist playlist, PlaylistEntity entity) {
    entity.setTitle(playlist.title());
    entity.setDescription(playlist.description());
  }
}
