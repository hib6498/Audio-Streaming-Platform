package org.hib6498.audio_streaming.upload;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import org.hib6498.audio_streaming.track.TrackDeleted;
import org.junit.jupiter.api.Test;

class UploadSessionCleanupTest {

  private final StorageStatusRepository repository = mock(StorageStatusRepository.class);
  private final UploadSessionCleanup cleanup = new UploadSessionCleanup(repository);

  @Test
  void a_deleted_track_takes_its_upload_session_with_it() {
    cleanup.onTrackDeleted(new TrackDeleted(10L));

    verify(repository).deleteByTrackId(10L);
  }
}
