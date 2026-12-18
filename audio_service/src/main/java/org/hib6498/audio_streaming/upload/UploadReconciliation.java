package org.hib6498.audio_streaming.upload;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.IntSupplier;
import lombok.extern.slf4j.Slf4j;
import org.hib6498.audio_streaming.exceptions.NotFoundException;
import org.hib6498.audio_streaming.store.ObjectStorage;
import org.hib6498.audio_streaming.store.StorageKeys;
import org.hib6498.audio_streaming.track.TrackLifecycle;
import org.hib6498.audio_streaming.track.domain.TrackStatus;
import org.hib6498.audio_streaming.upload.domain.UploadStatus;
import org.hib6498.audio_streaming.upload.events.TrackProcessEvent;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Makes sure no upload is left half-way, whatever crashed or got lost. Two jobs, both safe to run
 * on any number of instances and any number of times:
 *
 * <ul>
 *   <li><b>Encodings that never answered.</b> An upload whose job was queued long ago and whose
 *       track is still ENCODING is looked at in storage. The result is there: the answer message
 *       was lost, so the track becomes READY. Only the source is there: the job is sent again (a
 *       limited number of times). Neither: the file is gone, the track FAILED.
 *   <li><b>Abandoned uploads.</b> A draft whose upload window closed long ago, with no
 *       completion, is removed together with whatever the client managed to upload.
 * </ul>
 *
 * Storage is asked with no database transaction open; each change is its own short transaction.
 * Nothing here can break a track that is progressing normally: it acts only on what is overdue, and
 * every action is re-checked at the moment it is taken.
 */
@Slf4j
@Service
public class UploadReconciliation {
  static final String LOST_FILE_REASON = "The audio file was lost before it could be processed.";

  private final StorageStatusRepository sessions;
  private final TrackLifecycle tracks;
  private final ObjectStorage storage;
  private final TranscodeJobPublisher jobs;
  private final Clock clock;
  private final TransactionTemplate transaction;
  private final EncodingMetrics metrics;
  private final Duration encodingTimeout;
  private final int maxRedispatches;
  private final Duration abandonedAfter;
  private final int batchSize;

  public UploadReconciliation(
      StorageStatusRepository sessions,
      TrackLifecycle tracks,
      ObjectStorage storage,
      TranscodeJobPublisher jobs,
      Clock clock,
      TransactionTemplate transaction,
      EncodingMetrics metrics,
      @Value("${uploads.encoding-timeout-minutes:30}") long encodingTimeoutMinutes,
      @Value("${uploads.max-redispatches:3}") int maxRedispatches,
      @Value("${uploads.abandoned-after-hours:24}") long abandonedAfterHours,
      @Value("${uploads.reconcile-batch-size:50}") int batchSize) {
    this.sessions = sessions;
    this.tracks = tracks;
    this.storage = storage;
    this.jobs = jobs;
    this.clock = clock;
    this.transaction = transaction;
    this.metrics = metrics;
    this.encodingTimeout = Duration.ofMinutes(encodingTimeoutMinutes);
    this.maxRedispatches = maxRedispatches;
    this.abandonedAfter = Duration.ofHours(abandonedAfterHours);
    this.batchSize = batchSize;
  }

  /**
   * The answer for this track has been taken in; the upload needs no more watching. Uses the
   * transaction template, not {@code @Transactional}: this class calls it on itself, and a call
   * from inside the object does not pass through Spring's proxy, so an annotation would silently
   * do nothing there. (It joins the caller's transaction when there is one.)
   */
  public void settle(Long trackId) {
    settle(trackId, null);
  }

  /**
   * The same, and says how the encoding ended ({@link EncodingMetrics#SUCCEEDED} and the like), so
   * the time it took is recorded. {@code null} records nothing: used when only the bookkeeping was
   * missing and the time would mean nothing.
   */
  public void settle(Long trackId, String outcome) {
    AtomicReference<Duration> took = new AtomicReference<>();
    transaction.executeWithoutResult(
        status ->
            sessions
                .findByTrackId(trackId)
                .filter(session -> session.getSettledAt() == null)
                .ifPresent(
                    session -> {
                      Timestamp now = now();
                      session.setSettledAt(now);
                      if (session.getCompletedAt() != null) {
                        took.set(
                            Duration.between(
                                session.getCompletedAt().toInstant(), now.toInstant()));
                      }
                    }));
    if (outcome != null && took.get() != null) metrics.encoded(took.get(), outcome);
  }

  // ---------------------------------------------------------------- encodings that never answered

  /** Looks at the overdue encodings; returns how many it acted on. */
  public int sweepStuckEncodings() {
    Timestamp before = Timestamp.from(clock.instant().minus(encodingTimeout));
    List<Long> overdue =
        sessions.findUnansweredCompletedBefore(
            UploadStatus.COMPLETED, before, PageRequest.of(0, batchSize));
    int acted = 0;
    for (Long sessionId : overdue) {
      acted += guarded("sweep", () -> sweepOne(sessionId) ? 1 : 0);
    }
    return acted;
  }

  /**
   * One unit of work under a correlation id of its own (so what it sends and logs can be followed),
   * and under its own safety net: one upload that cannot be handled must not stop the others.
   */
  private int guarded(String prefix, IntSupplier work) {
    MDC.put("correlationId", prefix + "-" + UUID.randomUUID());
    try {
      return work.getAsInt();
    } catch (RuntimeException e) {
      log.warn("Reconciliation step failed; it will be tried again on the next run", e);
      return 0;
    } finally {
      MDC.remove("correlationId");
    }
  }

  /** What step one found out about an upload. */
  private record Overdue(Long trackId, String objectKey, int redispatches) {}

  private boolean sweepOne(Long sessionId) {
    Optional<Overdue> overdue =
        transaction.execute(
            status ->
                sessions
                    .findById(sessionId)
                    .filter(s -> s.getSettledAt() == null)
                    .map(s -> new Overdue(s.getTrackId(), s.getS3Key(), s.getRedispatches())));
    if (overdue.isEmpty()) return false;
    Long trackId = overdue.get().trackId();

    TrackStatus status;
    try {
      status = tracks.statusOf(trackId);
    } catch (NotFoundException gone) {
      settle(trackId); // the track was deleted; there is nothing to watch
      return false;
    }
    if (status != TrackStatus.ENCODING) {
      settle(trackId); // the answer was taken in, only the bookkeeping was missed
      return false;
    }

    // Storage is asked with no transaction open.
    if (storage.stat(StorageKeys.streamObject(trackId)).isPresent()) {
      log.warn("Track {} was encoded but its answer never arrived: marking it ready", trackId);
      tracks.markReady(trackId, StorageKeys.streamKey(trackId));
      settle(trackId, EncodingMetrics.RECOVERED);
      metrics.reconciled(EncodingMetrics.RECOVERED);
      return true;
    }
    if (storage.stat(StorageKeys.uploadObject(trackId)).isPresent()
        && overdue.get().redispatches() < maxRedispatches) {
      return sendAgain(sessionId, overdue.get());
    }
    log.warn("Track {} has neither a result nor a source: marking it failed", trackId);
    tracks.markFailed(trackId, LOST_FILE_REASON);
    settle(trackId, EncodingMetrics.LOST);
    metrics.reconciled(EncodingMetrics.LOST);
    return true;
  }

  private boolean sendAgain(Long sessionId, Overdue overdue) {
    Boolean sent =
        transaction.execute(
            status -> {
              StorageStatusEntity session =
                  sessions.findByIdForUpdate(sessionId).orElse(null);
              // Someone answered, or another instance got here first, since step one.
              if (session == null
                  || session.getSettledAt() != null
                  || session.getRedispatches() != overdue.redispatches()) {
                return false;
              }
              session.setRedispatches(session.getRedispatches() + 1);
              session.setCompletedAt(now()); // the clock starts again
              jobs.publish(
                  TrackProcessEvent.of(
                      overdue.trackId(), overdue.objectKey(), StorageKeys.streamKey(overdue.trackId())));
              return true;
            });
    if (Boolean.TRUE.equals(sent)) {
      metrics.reconciled(EncodingMetrics.RESENT);
      log.warn(
          "No answer for track {}: sent the transcode job again (attempt {})",
          overdue.trackId(),
          overdue.redispatches() + 2);
    }
    return Boolean.TRUE.equals(sent);
  }

  // ---------------------------------------------------------------- abandoned uploads

  /** Removes drafts nobody finished uploading; returns how many it removed. */
  public int discardAbandonedUploads() {
    Timestamp before = Timestamp.from(clock.instant().minus(abandonedAfter));
    List<Long> abandoned =
        sessions.findPendingExpiredBefore(
            UploadStatus.PENDING, before, PageRequest.of(0, batchSize));
    int removed = 0;
    for (Long sessionId : abandoned) {
      removed += guarded("abandoned", () -> discardOne(sessionId, before) ? 1 : 0);
    }
    return removed;
  }

  private boolean discardOne(Long sessionId, Timestamp before) {
    Boolean discarded =
        transaction.execute(
            status -> {
              StorageStatusEntity session = sessions.findByIdForUpdate(sessionId).orElse(null);
              // Completed, or its window moved, since the list was made.
              if (session == null
                  || session.getStatus() != UploadStatus.PENDING
                  || !session.getExpiresAt().before(before)) {
                return false;
              }
              Long trackId = session.getTrackId();
              if (tracks.discardDraft(trackId)) {
                return true; // the track's removal takes the session with it
              }
              sessions.deleteByTrackId(trackId); // no draft to remove: the session is leftover
              return true;
            });
    if (Boolean.TRUE.equals(discarded)) {
      metrics.reconciled(EncodingMetrics.ABANDONED);
      log.info("Removed an abandoned upload | session={}", sessionId);
    }
    return Boolean.TRUE.equals(discarded);
  }

  private Timestamp now() {
    return Timestamp.from(clock.instant());
  }
}
