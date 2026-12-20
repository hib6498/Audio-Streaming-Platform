package org.hib6498.audio_streaming.playlist.domain;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.hib6498.audio_streaming.domain.InvalidInputException;
import org.hib6498.audio_streaming.domain.Issue;

/**
 * A playlist's own rules. Plain Java, like {@code Track}: the use case loads the stored row into
 * one of these, asks it, and writes the answer back.
 *
 * <p>A title is required, trimmed and at most {@value #MAX_TITLE_LENGTH} characters. A description
 * is optional, trimmed and at most {@value #MAX_DESCRIPTION_LENGTH}; null or blank means "none".
 * Only the owner may change the playlist or its entries, but anyone may see it, so a caller who is
 * not the owner is refused (403), never told it does not exist. The entries are not part of this
 * class: they are read a page at a time and changed with single statements.
 */
public final class Playlist {
  public static final int MAX_TITLE_LENGTH = 255;
  public static final int MAX_DESCRIPTION_LENGTH = 255;

  private final Long id;
  private final Long ownerId;
  private String title;
  private String description;

  private Playlist(Long id, Long ownerId, String title, String description) {
    this.id = id;
    this.ownerId = ownerId;
    this.title = title;
    this.description = description;
  }

  /** A new playlist. Every problem found is reported together. */
  public static Playlist create(Long ownerId, String title, String description) {
    Objects.requireNonNull(ownerId, "a playlist needs an owner");
    List<Issue> issues = new ArrayList<>(titleIssues(title));
    issues.addAll(descriptionIssues(description));
    if (!issues.isEmpty()) throw new InvalidInputException(issues);
    return new Playlist(null, ownerId, title.strip(), normalized(description));
  }

  /**
   * A playlist as it was stored. The rules are not re-checked: what is stored was accepted once.
   */
  public static Playlist rehydrate(Long id, Long ownerId, String title, String description) {
    return new Playlist(id, ownerId, title, description);
  }

  public Long id() {
    return id;
  }

  public Long ownerId() {
    return ownerId;
  }

  public String title() {
    return title;
  }

  public String description() {
    return description;
  }

  // ---------------------------------------------------------------- who may change it

  public boolean isOwnedBy(Long userId) {
    return userId != null && userId.equals(ownerId);
  }

  public void requireOwnedBy(Long userId) {
    if (!isOwnedBy(userId)) throw new NotPlaylistOwnerException();
  }

  // ---------------------------------------------------------------- changing it

  /**
   * Applies a partial change. A field that was not given is left alone; one that was given as null
   * clears the description and is an error for the title. At least one field must be given. Nothing
   * changes unless everything is valid.
   */
  public void edit(
      boolean titleGiven, String newTitle, boolean descriptionGiven, String newDescription) {
    List<Issue> issues = new ArrayList<>();
    if (!titleGiven && !descriptionGiven) {
      issues.add(new Issue("body", "at least one of title or description is required"));
    }
    if (titleGiven) issues.addAll(titleIssues(newTitle));
    if (descriptionGiven) issues.addAll(descriptionIssues(newDescription));
    if (!issues.isEmpty()) throw new InvalidInputException(issues);

    if (titleGiven) this.title = newTitle.strip();
    if (descriptionGiven) this.description = normalized(newDescription);
  }

  // ---------------------------------------------------------------- the details

  /** Everything wrong with a title, so it can be reported with other problems. */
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

  /** Everything wrong with a description. Null and blank are fine: they mean "no description". */
  public static List<Issue> descriptionIssues(String description) {
    List<Issue> issues = new ArrayList<>();
    if (description != null && description.strip().length() > MAX_DESCRIPTION_LENGTH) {
      issues.add(
          new Issue("description", "must be at most " + MAX_DESCRIPTION_LENGTH + " characters"));
    }
    return issues;
  }

  private static String normalized(String description) {
    if (description == null) return null;
    String trimmed = description.strip();
    return trimmed.isEmpty() ? null : trimmed;
  }
}
