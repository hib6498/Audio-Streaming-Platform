package org.hib6498.audio_streaming.track;

import lombok.extern.slf4j.Slf4j;
import org.hib6498.audio_streaming.store.ObjectStorage;
import org.hib6498.audio_streaming.store.StorageKey;
import org.hib6498.audio_streaming.store.StorageKeys;
import org.hib6498.audio_streaming.utils.AfterCommit;

/**
 * Removing a deleted track's files. Files go only once the rows are really gone: a leftover file is
 * harmless, a row that points at a deleted file is not.
 */
@Slf4j
final class TrackStoredFiles {
  private TrackStoredFiles() {}

  /**
   * Once the surrounding transaction has committed, removes every file the track may have. Both
   * audio keys are removed because which of them exists depends on how far the track got.
   */
  static void removeAfterCommit(ObjectStorage storage, Long trackId, String artworkKey) {
    AfterCommit.run(() -> remove(storage, trackId, artworkKey));
  }

  private static void remove(ObjectStorage storage, Long trackId, String artworkKey) {
    deleteQuietly(trackId, () -> storage.delete(StorageKeys.uploadObject(trackId)));
    deleteQuietly(trackId, () -> storage.delete(StorageKeys.streamObject(trackId)));
    if (artworkKey != null) {
      deleteQuietly(trackId, () -> storage.delete(StorageKey.assets(artworkKey)));
    }
  }

  private static void deleteQuietly(Long trackId, Runnable deletion) {
    try {
      deletion.run();
    } catch (RuntimeException e) {
      log.warn("Could not delete a stored file of deleted track {}", trackId, e);
    }
  }
}
