package org.hib6498.audio_streaming.catalog;

import org.hib6498.audio_streaming.configs.RabbitMQConfig;
import org.hib6498.audio_streaming.playlist.PlaylistCreated;
import org.hib6498.audio_streaming.playlist.PlaylistDeleted;
import org.hib6498.audio_streaming.track.TrackDeleted;
import org.hib6498.audio_streaming.track.TrackPublished;
import org.hib6498.common.outbox.OutboxWriter;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Tells other services what exists. The listeners run in the publisher's transaction, so a
 * message is stored exactly when the change it reports is.
 */
@Component
public class CatalogPublisher {
  private final OutboxWriter outbox;

  public CatalogPublisher(OutboxWriter outbox) {
    this.outbox = outbox;
  }

  @EventListener
  public void on(TrackPublished event) {
    publish(CatalogChanged.TRACK_PUBLISHED, event.trackId());
  }

  @EventListener
  public void on(TrackDeleted event) {
    publish(CatalogChanged.TRACK_DELETED, event.trackId());
  }

  @EventListener
  public void on(PlaylistCreated event) {
    publish(CatalogChanged.PLAYLIST_CREATED, event.playlistId());
  }

  @EventListener
  public void on(PlaylistDeleted event) {
    publish(CatalogChanged.PLAYLIST_DELETED, event.playlistId());
  }

  void publish(String type, Long id) {
    outbox.enqueue(
        RabbitMQConfig.CATALOG_EXCHANGE,
        type,
        new CatalogChanged(CatalogChanged.SCHEMA_VERSION, type, id));
  }
}
