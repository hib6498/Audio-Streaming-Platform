package org.hib6498.engagement.catalog;

import lombok.extern.slf4j.Slf4j;
import org.hib6498.engagement.configs.RabbitMQConfig;
import org.slf4j.MDC;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.support.AmqpHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class CatalogListener {
  private final CatalogRepository catalog;

  private final CatalogService catalogService;

  public CatalogListener(CatalogRepository catalog, CatalogService catalogService) {
    this.catalogService = catalogService;
    this.catalog = catalog;
  }

  @RabbitListener(queues = RabbitMQConfig.CATALOG_QUEUE)
  public void onCatalogChanged(
      CatalogChanged event,
      @Header(name = AmqpHeaders.CORRELATION_ID, required = false) String correlationId) {
    withCorrelationId(correlationId, () -> apply(event));
  }

  @RabbitListener(queues = RabbitMQConfig.USERS_QUEUE)
  public void onUserChanged(
      UserProfileChanged event,
      @Header(name = AmqpHeaders.CORRELATION_ID, required = false) String correlationId) {
    withCorrelationId(
        correlationId,
        () -> {
          requireKnownVersion(event.schemaVersion(), UserProfileChanged.SCHEMA_VERSION);
          if (event.userId() == null) throw reject("a user event needs userId");
          catalog.present(CatalogType.ARTIST, event.userId());
        });
  }

  private void apply(CatalogChanged event) {
    requireKnownVersion(event.schemaVersion(), CatalogChanged.SCHEMA_VERSION);
    if (event.type() == null || event.id() == null) throw reject("type and id are required");
    long id = event.id();
    switch (event.type()) {
      case "track.published" -> catalog.present(CatalogType.TRACK, id);
      case "track.deleted" -> catalogService.trackDeleted(id);
      case "playlist.created" -> catalog.present(CatalogType.PLAYLIST, id);
      case "playlist.deleted" -> catalog.deleted(CatalogType.PLAYLIST, id);
      case "artist.upserted" -> catalog.present(CatalogType.ARTIST, id);
      default -> throw reject("unknown catalog event type " + event.type());
    }
  }

  private static void requireKnownVersion(Integer version, int newest) {
    if (version != null && version > newest) throw reject("unsupported schemaVersion " + version);
  }

  private static void withCorrelationId(String correlationId, Runnable work) {
    if (correlationId != null) MDC.put("correlationId", correlationId);
    try {
      work.run();
    } finally {
      MDC.remove("correlationId");
    }
  }

  private static AmqpRejectAndDontRequeueException reject(String reason) {
    log.error("Rejecting message: {}", reason);
    return new AmqpRejectAndDontRequeueException(reason);
  }
}
