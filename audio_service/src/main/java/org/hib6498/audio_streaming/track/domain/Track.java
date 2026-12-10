package org.hib6498.audio_streaming.track.domain;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.hib6498.audio_streaming.domain.InvalidInputException;
import org.hib6498.audio_streaming.domain.Issue;

/**
 * A track and every rule about it. Plain Java: no framework, no database, no clock. The services
 * load the stored rows into one of these, ask it, and write the answer back.
 *
 * <p>Lifecycle: DRAFT, then ENCODING once the file is uploaded, then READY or FAILED when the
 * transcoder reports. Nothing else is allowed. Who may see or change a track is decided here and
 * nowhere else: the owner always; everyone else only once it is READY.
 */
public final class Track {
  public static final int MAX_TITLE_LENGTH = 255;
  public static final int MAX_FEATURED_ARTISTS = 10;
  public static final int MAX_FAILURE_REASON_LENGTH = 1000;

  private static final String FEATURED = "featuredArtistIds";

  private final Long id;
  private final Long ownerId;
  private String title;
  private TrackStatus status;
  private String streamKey;
  private String failureReason;
  private List<Long> featuredArtistIds;

  private Track(
      Long id,
      String title,
      TrackStatus status,
      String streamKey,
      String failureReason,
      Long ownerId,
      List<Long> featuredArtistIds) {
    this.id = id;
    this.title = title;
    this.status = status;
    this.streamKey = streamKey;
    this.failureReason = failureReason;
    this.ownerId = ownerId;
    this.featuredArtistIds = featuredArtistIds;
  }

  // ---------------------------------------------------------------- creating

  /** A new track that has no file yet. */
  public static Track draft(String title, Long ownerId) {
    Objects.requireNonNull(ownerId, "a track needs an owner");
    List<Issue> issues = titleIssues(title);
    if (!issues.isEmpty()) throw new InvalidInputException(issues);
    return new Track(null, title.strip(), TrackStatus.DRAFT, null, null, ownerId, List.of());
  }

  /** A track as it was stored. The rules are not re-checked: what is stored was accepted once. */
  public static Track rehydrate(
      Long id,
      String title,
      TrackStatus status,
      String streamKey,
      String failureReason,
      Long ownerId,
      Collection<Long> featuredArtistIds) {
    if (ownerId == null) throw new IllegalStateException("Track " + id + " has no owner");
    return new Track(
        id, title, status, streamKey, failureReason, ownerId, List.copyOf(featuredArtistIds));
  }

  // ---------------------------------------------------------------- reading

  public Long id() {
    return id;
  }

  public Long ownerId() {
    return ownerId;
  }

  public String title() {
    return title;
  }

  public TrackStatus status() {
    return status;
  }

  public String streamKey() {
    return streamKey;
  }

  public String failureReason() {
    return failureReason;
  }

  public List<Long> featuredArtistIds() {
    return featuredArtistIds;
  }

  // ---------------------------------------------------------------- who may do what

  public boolean isOwnedBy(Long userId) {
    return userId != null && ownerId.equals(userId);
  }

  /** The owner always; everyone else (even anonymous) only once the track is READY. */
  public boolean isVisibleTo(Long userId) {
    return status == TrackStatus.READY || isOwnedBy(userId);
  }

  public void requireVisibleTo(Long userId) {
    if (!isVisibleTo(userId)) throw new TrackNotVisibleException();
  }

  /**
   * For changing the track. A track the caller may not see yet answers as missing, so its
   * existence is not revealed; one they can see but do not own is refused.
   */
  public void requireOwnedBy(Long userId) {
    if (isOwnedBy(userId)) return;
    requireVisibleTo(userId);
    throw new NotTrackOwnerException();
  }

  /** What went wrong with the transcode, for the owner of a FAILED track only. */
  public Optional<String> failureReasonFor(Long userId) {
    if (status != TrackStatus.FAILED || !isOwnedBy(userId)) return Optional.empty();
    return Optional.ofNullable(failureReason);
  }

  /** Streaming, and adding to a playlist, need a playable track. */
  public void requireReady() {
    if (status != TrackStatus.READY) throw new TrackNotReadyException();
  }

  // ---------------------------------------------------------------- the details

  public void rename(String newTitle) {
    List<Issue> issues = titleIssues(newTitle);
    if (!issues.isEmpty()) throw new InvalidInputException(issues);
    this.title = newTitle.strip();
  }

  /** Replaces the featured artists. Duplicates collapse; the owner is never a featured artist. */
  public void replaceFeaturedArtists(List<Long> userIds) {
    List<Issue> issues = featuredArtistIssues(userIds, ownerId);
    if (!issues.isEmpty()) throw new InvalidInputException(issues);
    this.featuredArtistIds = List.copyOf(new LinkedHashSet<>(userIds));
  }

  /** Everything wrong with a title, so a caller can report it together with other problems. */
  public static List<Issue> titleIssues(String title) {
    List<Issue> issues = new ArrayList<>();
    if (title == null) {
      issues.add(new Issue("title", "must not be null"));
      return issues;
    }
    String trimmed = title.strip();
    if (trimmed.isEmpty()) {
      issues.add(new Issue("title", "must not be blank"));
    } else if (trimmed.length() > MAX_TITLE_LENGTH) {
      issues.add(new Issue("title", "must be at most " + MAX_TITLE_LENGTH + " characters"));
    }
    return issues;
  }

  /**
   * Everything wrong with a list of featured artists that can be told without asking anyone
   * whether the users exist: no null list or null id, at most {@value #MAX_FEATURED_ARTISTS}
   * distinct ids, and not the owner.
   */
  public static List<Issue> featuredArtistIssues(List<Long> userIds, Long ownerId) {
    List<Issue> issues = new ArrayList<>();
    if (userIds == null) {
      issues.add(
          new Issue(FEATURED, "must not be null; use [] to remove all featured artists"));
      return issues;
    }
    if (userIds.stream().anyMatch(Objects::isNull)) {
      issues.add(new Issue(FEATURED, "must not contain null"));
      return issues;
    }
    Set<Long> distinct = new LinkedHashSet<>(userIds);
    if (distinct.size() > MAX_FEATURED_ARTISTS) {
      issues.add(
          new Issue(FEATURED, "must contain at most " + MAX_FEATURED_ARTISTS + " distinct ids"));
    } else if (distinct.contains(ownerId)) {
      issues.add(new Issue(FEATURED, "must not contain the owner"));
    }
    return issues;
  }

  // ---------------------------------------------------------------- lifecycle

  /** The file is uploaded and the transcode job is about to be sent: DRAFT to ENCODING. */
  public void startEncoding() {
    if (status != TrackStatus.DRAFT) {
      throw new IllegalTrackTransitionException(id, status, "start encoding");
    }
    this.status = TrackStatus.ENCODING;
  }

  /**
   * The transcoder succeeded: ENCODING to READY, playable from {@code key}. The same result
   * arriving again changes nothing and returns false; anything else is a transition that cannot
   * happen.
   */
  public boolean completeTranscode(String key) {
    if (key == null || key.isBlank()) {
      throw new IllegalArgumentException("a finished transcode needs the key of its output");
    }
    if (status == TrackStatus.READY && key.equals(streamKey)) return false;
    if (status != TrackStatus.ENCODING) {
      throw new IllegalTrackTransitionException(id, status, "become ready");
    }
    this.status = TrackStatus.READY;
    this.streamKey = key;
    this.failureReason = null;
    return true;
  }

  /**
   * The transcoder failed: ENCODING to FAILED, keeping at most {@value #MAX_FAILURE_REASON_LENGTH}
   * characters of its reason. A failure that arrives late (the track is already READY or FAILED)
   * changes nothing and returns false: it must never undo a track that works.
   */
  public boolean failTranscode(String reason) {
    if (status != TrackStatus.ENCODING) return false;
    this.status = TrackStatus.FAILED;
    this.failureReason =
        reason == null || reason.length() <= MAX_FAILURE_REASON_LENGTH
            ? reason
            : reason.substring(0, MAX_FAILURE_REASON_LENGTH);
    return true;
  }
}
