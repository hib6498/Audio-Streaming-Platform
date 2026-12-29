package org.hib6498.audio_streaming.catalog;

/**
 * "Something in the catalog appeared or went away". A contract: see {@code
 * contracts/events/README.md}. The type is also the routing key.
 */
public record CatalogChanged(int schemaVersion, String type, Long id) {
  public static final int SCHEMA_VERSION = 1;

  public static final String TRACK_PUBLISHED = "track.published";
  public static final String TRACK_DELETED = "track.deleted";
  public static final String PLAYLIST_CREATED = "playlist.created";
  public static final String PLAYLIST_DELETED = "playlist.deleted";
  public static final String ARTIST_UPSERTED = "artist.upserted";
}
