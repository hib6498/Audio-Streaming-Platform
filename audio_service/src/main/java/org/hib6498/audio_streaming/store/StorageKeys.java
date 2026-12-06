package org.hib6498.audio_streaming.store;

import java.util.Objects;
import java.util.UUID;

/**
 * The only place that decides what an object key looks like. Keys are built from ids, never from
 * user-supplied text, so they are always URL-safe and unique per track.
 */
public final class StorageKeys {
  private StorageKeys() {}

  /** Where the browser uploads the original file. */
  public static String uploadKey(Long trackId) {
    return "uploads/" + requireId(trackId) + "/source";
  }

  /** Where the worker puts the transcoded file that listeners stream. */
  public static String streamKey(Long trackId) {
    return "tracks/" + requireId(trackId) + "/audio.ogg";
  }

  public static StorageKey uploadObject(Long trackId) {
    return StorageKey.tracks(uploadKey(trackId));
  }

  public static StorageKey streamObject(Long trackId) {
    return StorageKey.tracks(streamKey(trackId));
  }

  /**
   * A new artwork image of a track. Every replacement gets a new key (the version), so an old and
   * a new image never overwrite each other and a failed request cannot corrupt the current one.
   * The extension must come from the server's own idea of the file type, never from the client.
   */
  public static StorageKey trackArtwork(Long trackId, UUID version, String extension) {
    return StorageKey.assets(
        "artwork/tracks/" + requireId(trackId) + "/" + version + "." + extension);
  }

  private static Long requireId(Long trackId) {
    return Objects.requireNonNull(trackId, "trackId");
  }
}
