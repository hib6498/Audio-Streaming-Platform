package org.hib6498.audio_streaming.catalog;

import java.util.List;
import java.util.function.BiFunction;
import org.hib6498.audio_streaming.playlist.PlaylistQueryService;
import org.hib6498.audio_streaming.track.TrackQueryService;
import org.hib6498.audio_streaming.user.UserService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Announces everything that already exists, for a consumer that was not there when it was
 * created. Safe to repeat: consumers ignore what they already know.
 */
@Service
public class CatalogBackfill {
  private static final int BATCH_SIZE = 500;

  private final TrackQueryService tracks;
  private final PlaylistQueryService playlists;
  private final UserService users;
  private final CatalogPublisher publisher;
  private final TransactionTemplate transaction;

  public CatalogBackfill(
      TrackQueryService tracks,
      PlaylistQueryService playlists,
      UserService users,
      CatalogPublisher publisher,
      TransactionTemplate transaction) {
    this.tracks = tracks;
    this.playlists = playlists;
    this.users = users;
    this.publisher = publisher;
    this.transaction = transaction;
  }

  public record Result(int tracks, int playlists, int artists) {}

  public Result run() {
    return new Result(
        announce(CatalogChanged.TRACK_PUBLISHED, tracks::readyIdsAfter),
        announce(CatalogChanged.PLAYLIST_CREATED, playlists::idsAfter),
        announce(CatalogChanged.ARTIST_UPSERTED, users::idsAfter));
  }

  private int announce(String type, BiFunction<Long, Integer, List<Long>> idsAfter) {
    int total = 0;
    long after = 0;
    List<Long> ids;
    do {
      long from = after;
      // one transaction per batch, so a large catalog never holds one open for long
      ids =
          transaction.execute(
              status -> {
                List<Long> batch = idsAfter.apply(from, BATCH_SIZE);
                batch.forEach(id -> publisher.publish(type, id));
                return batch;
              });
      total += ids.size();
      if (!ids.isEmpty()) after = ids.get(ids.size() - 1);
    } while (ids.size() == BATCH_SIZE);
    return total;
  }
}
