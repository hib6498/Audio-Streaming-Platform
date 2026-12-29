package org.hib6498.audio_streaming.playlist;

import java.sql.Timestamp;
import java.time.Clock;
import org.hib6498.audio_streaming.cache.Generation;
import org.hib6498.audio_streaming.cache.ResponseCache;
import org.hib6498.audio_streaming.playlist.domain.Playlist;
import org.hib6498.audio_streaming.playlist.dtos.CreatePlaylistRequest;
import org.hib6498.audio_streaming.playlist.dtos.PatchPlaylistRequest;
import org.hib6498.audio_streaming.playlist.dtos.PlaylistResponse;
import org.hib6498.audio_streaming.track.TrackQueryService;
import org.hib6498.audio_streaming.user.UserService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Everything that changes a playlist: one public method per business operation, each holding its
 * own transaction boundary. The rules (what a valid title is, who may change a playlist) are the
 * domain's ({@link Playlist}); reads live in {@link PlaylistQueryService}.
 */
@Service
public class PlaylistService {
  private final PlaylistRepository playlistRepository;
  private final PlaylistTrackRepository playlistTrackRepository;
  private final PlaylistQueryService playlistQueryService;
  private final TrackQueryService trackQueryService;
  private final UserService userService;
  private final Clock clock;
  private final TransactionTemplate transaction;
  private final ResponseCache responseCache;
  private final ApplicationEventPublisher events;

  public PlaylistService(
      PlaylistRepository playlistRepository,
      PlaylistTrackRepository playlistTrackRepository,
      PlaylistQueryService playlistQueryService,
      TrackQueryService trackQueryService,
      UserService userService,
      Clock clock,
      TransactionTemplate transaction,
      ResponseCache responseCache,
      ApplicationEventPublisher events) {
    this.events = events;
    this.responseCache = responseCache;
    this.playlistRepository = playlistRepository;
    this.playlistTrackRepository = playlistTrackRepository;
    this.playlistQueryService = playlistQueryService;
    this.trackQueryService = trackQueryService;
    this.userService = userService;
    this.clock = clock;
    this.transaction = transaction;
  }

  /**
   * Creates a playlist owned by the caller and answers with it. The caller must be a known user,
   * which may mean a call to auth_service, so that is settled first with no transaction open.
   */
  public PlaylistResponse create(Long callerId, CreatePlaylistRequest request) {
    userService.ensureKnown(callerId);
    return transaction.execute(status -> createInTransaction(callerId, request));
  }

  private PlaylistResponse createInTransaction(Long ownerId, CreatePlaylistRequest request) {
    Playlist playlist = Playlist.create(ownerId, request.title(), request.description());
    PlaylistEntity entity = PlaylistDomainMapper.toNewEntity(playlist);
    PlaylistDomainMapper.writeBack(playlist, entity);
    responseCache.invalidate(Generation.PLAYLISTS);
    // Flushed so the row's creation time is set before the answer is built from it.
    PlaylistEntity saved = playlistRepository.saveAndFlush(entity);
    events.publishEvent(new PlaylistCreated(saved.getPlaylistId()));
    return playlistQueryService.toResponse(saved);
  }

  /** The answer is the playlist as it now is, read in the transaction that changed it. */
  @Transactional
  public PlaylistResponse update(Long playlistId, Long callerId, PatchPlaylistRequest patch) {
    PlaylistEntity entity = playlistQueryService.find(playlistId);
    Playlist playlist = PlaylistDomainMapper.toDomain(entity);
    playlist.requireOwnedBy(callerId);

    playlist.edit(patch.hasTitle(), patch.title(), patch.hasDescription(), patch.description());
    PlaylistDomainMapper.writeBack(playlist, entity);
    responseCache.invalidate(Generation.PLAYLISTS);
    return playlistQueryService.toResponse(entity);
  }

  /** Removes the playlist and its entries, never the tracks. */
  @Transactional
  public void delete(Long playlistId, Long callerId) {
    PlaylistEntity entity = requireOwned(playlistId, callerId);
    playlistTrackRepository.deleteAllOfPlaylist(playlistId);
    playlistRepository.delete(entity);
    events.publishEvent(new PlaylistDeleted(playlistId));
    responseCache.invalidate(Generation.PLAYLISTS);
  }

  /**
   * Adding a track that is already in the playlist changes nothing. The order of the checks is part
   * of the contract: the playlist's owner is checked before the track is even looked up, so someone
   * else's playlist never reveals whether a track exists.
   */
  @Transactional
  public void addTrack(Long playlistId, Long trackId, Long callerId) {
    requireOwned(playlistId, callerId);

    // Missing or hidden from the caller: TRACK_NOT_FOUND. Visible but not READY: TRACK_NOT_READY.
    trackQueryService.requireReadyFor(trackId, callerId);
    playlistTrackRepository.addIfAbsent(playlistId, trackId, Timestamp.from(clock.instant()));
    responseCache.invalidate(Generation.PLAYLISTS);
  }

  /** Removing a track that is not there, or that no longer exists, is not an error. */
  @Transactional
  public void removeTrack(Long playlistId, Long trackId, Long callerId) {
    requireOwned(playlistId, callerId);
    playlistTrackRepository.deleteEntry(playlistId, trackId);
    responseCache.invalidate(Generation.PLAYLISTS);
  }

  /** The playlist row, once the domain agrees the caller owns it (403 otherwise). */
  private PlaylistEntity requireOwned(Long playlistId, Long callerId) {
    PlaylistEntity entity = playlistQueryService.find(playlistId);
    PlaylistDomainMapper.toDomain(entity).requireOwnedBy(callerId);
    return entity;
  }
}
