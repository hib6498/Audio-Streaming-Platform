package org.hib6498.audio_streaming.upload;

import org.hib6498.audio_streaming.track.TrackDeleted;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** A deleted track takes its upload session with it, inside the deleting transaction. */
@Component
public class UploadSessionCleanup {
  private final StorageStatusRepository storageStatusRepository;

  public UploadSessionCleanup(StorageStatusRepository storageStatusRepository) {
    this.storageStatusRepository = storageStatusRepository;
  }

  @EventListener
  public void onTrackDeleted(TrackDeleted event) {
    storageStatusRepository.deleteByTrackId(event.trackId());
  }
}
