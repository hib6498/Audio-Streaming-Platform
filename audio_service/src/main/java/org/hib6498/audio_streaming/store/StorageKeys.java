package org.hib6498.audio_streaming.store;

import java.util.Objects;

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

    private static Long requireId(Long trackId) {
        return Objects.requireNonNull(trackId, "trackId");
    }
}