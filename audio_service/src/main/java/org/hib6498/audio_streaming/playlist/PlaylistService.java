package org.hib6498.audio_streaming.playlist;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.hib6498.audio_streaming.exceptions.ApiException;
import org.hib6498.audio_streaming.exceptions.ApiExceptionHandler.FieldIssue;
import org.hib6498.audio_streaming.exceptions.ErrorCode;
import org.hib6498.audio_streaming.exceptions.ForbiddenException;
import org.hib6498.audio_streaming.exceptions.ValidationFailedException;
import org.hib6498.audio_streaming.playlist.dtos.CreatePlaylistRequest;
import org.hib6498.audio_streaming.playlist.dtos.PatchPlaylistRequest;
import org.hib6498.audio_streaming.track.TrackEntity;
import org.hib6498.audio_streaming.track.TrackQueryService;
import org.hib6498.audio_streaming.track.TrackStatus;
import org.hib6498.audio_streaming.user.UserInfoEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Everything that changes a playlist. Reads live in {@link PlaylistQueryService}. */
@Service
public class PlaylistService {
  static final int MAX_TITLE_LENGTH = 255;
  static final int MAX_DESCRIPTION_LENGTH = 255;

  private final PlaylistRepository playlistRepository;
  private final PlaylistTrackRepository playlistTrackRepository;
  private final PlaylistQueryService playlistQueryService;
  private final TrackQueryService trackQueryService;
  private final Clock clock;

  public PlaylistService(
      PlaylistRepository playlistRepository,
      PlaylistTrackRepository playlistTrackRepository,
      PlaylistQueryService playlistQueryService,
      TrackQueryService trackQueryService,
      Clock clock) {
    this.playlistRepository = playlistRepository;
    this.playlistTrackRepository = playlistTrackRepository;
    this.playlistQueryService = playlistQueryService;
    this.trackQueryService = trackQueryService;
    this.clock = clock;
  }

  @Transactional
  public PlaylistEntity create(UserInfoEntity owner, CreatePlaylistRequest request) {
    List<FieldIssue> issues = new ArrayList<>();
    String title = validTitle(request.title(), issues);
    String description = validDescription(request.description(), issues);
    if (!issues.isEmpty()) throw new ValidationFailedException(issues);

    return playlistRepository.save(
        new PlaylistEntity().setTitle(title).setDescription(description).setUserInfo(owner));
  }

  @Transactional
  public PlaylistEntity update(Long playlistId, Long callerId, PatchPlaylistRequest patch) {
    PlaylistEntity playlist = requireOwned(playlistId, callerId);

    List<FieldIssue> issues = new ArrayList<>();
    if (!patch.hasTitle() && !patch.hasDescription()) {
      issues.add(new FieldIssue("body", "at least one of title or description is required"));
    }
    String title = patch.hasTitle() ? validTitle(patch.title(), issues) : null;
    String description =
        patch.hasDescription() ? validDescription(patch.description(), issues) : null;
    if (!issues.isEmpty()) throw new ValidationFailedException(issues);

    if (patch.hasTitle()) playlist.setTitle(title);
    if (patch.hasDescription()) playlist.setDescription(description);
    return playlist;
  }

  /** Removes the playlist and its entries, never the tracks. */
  @Transactional
  public void delete(Long playlistId, Long callerId) {
    PlaylistEntity playlist = requireOwned(playlistId, callerId);
    playlistTrackRepository.deleteAllOfPlaylist(playlistId);
    playlistRepository.delete(playlist);
  }

  /**
   * Adding a track that is already in the playlist changes nothing. The order of the checks is part
   * of the contract: the playlist's owner is checked before the track is even looked up, so someone
   * else's playlist never reveals whether a track exists.
   */
  @Transactional
  public void addTrack(Long playlistId, Long trackId, Long callerId) {
    requireOwned(playlistId, callerId);

    // Missing, or not READY and not the caller's: TRACK_NOT_FOUND.
    TrackEntity track = trackQueryService.findVisible(trackId, callerId);
    if (track.getTrackStatus() != TrackStatus.READY) {
      throw new ApiException(ErrorCode.TRACK_NOT_READY, ErrorCode.TRACK_NOT_READY.defaultDetail());
    }
    playlistTrackRepository.addIfAbsent(playlistId, trackId, Timestamp.from(clock.instant()));
  }

  /** Removing a track that is not there, or that no longer exists, is not an error. */
  @Transactional
  public void removeTrack(Long playlistId, Long trackId, Long callerId) {
    requireOwned(playlistId, callerId);
    playlistTrackRepository.deleteEntry(playlistId, trackId);
  }

  /** Called when a track is deleted, inside that deletion's transaction. */
  public void deleteTrackInstances(TrackEntity track) {
    playlistTrackRepository.deleteAllByTrack(track);
  }

  /** Playlists are public, so a playlist that is not yours is visible and answers 403. */
  private PlaylistEntity requireOwned(Long playlistId, Long callerId) {
    PlaylistEntity playlist = playlistQueryService.find(playlistId);
    if (!Objects.equals(playlist.getUserInfo().getUserId(), callerId)) {
      throw new ForbiddenException("You do not own this playlist");
    }
    return playlist;
  }

  private static String validTitle(String title, List<FieldIssue> issues) {
    if (title == null) {
      issues.add(new FieldIssue("title", "must not be null"));
      return null;
    }
    String trimmed = title.strip();
    if (trimmed.isEmpty()) {
      issues.add(new FieldIssue("title", "must not be blank"));
    } else if (trimmed.length() > MAX_TITLE_LENGTH) {
      issues.add(new FieldIssue("title", "must be at most " + MAX_TITLE_LENGTH + " characters"));
    }
    return trimmed;
  }

  /** Null, or a blank text, means "no description". */
  private static String validDescription(String description, List<FieldIssue> issues) {
    if (description == null) return null;
    String trimmed = description.strip();
    if (trimmed.length() > MAX_DESCRIPTION_LENGTH) {
      issues.add(
          new FieldIssue(
              "description", "must be at most " + MAX_DESCRIPTION_LENGTH + " characters"));
    }
    return trimmed.isEmpty() ? null : trimmed;
  }
}
