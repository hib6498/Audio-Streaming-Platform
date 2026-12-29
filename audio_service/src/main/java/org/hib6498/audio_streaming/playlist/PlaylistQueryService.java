package org.hib6498.audio_streaming.playlist;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.hib6498.audio_streaming.api.PageParams;
import org.hib6498.audio_streaming.api.PageResponse;
import org.hib6498.audio_streaming.exceptions.ErrorCode;
import org.hib6498.audio_streaming.exceptions.NotFoundException;
import org.hib6498.audio_streaming.playlist.dtos.PlaylistResponse;
import org.hib6498.audio_streaming.user.UserRef;
import org.hib6498.audio_streaming.user.UserService;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Everything anyone may read about playlists themselves. Playlists are public, so nothing here is
 * hidden. The tracks of a playlist are listed by the browse module, which can see both sides.
 */
@Service
@Transactional(readOnly = true)
public class PlaylistQueryService {
  private static final Sort NEWEST_FIRST =
      Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("playlistId"));

  private final PlaylistRepository playlistRepository;
  private final PlaylistResponseMapper mapper;
  private final UserService userService;

  public PlaylistQueryService(
      PlaylistRepository playlistRepository,
      PlaylistResponseMapper mapper,
      UserService userService) {
    this.playlistRepository = playlistRepository;
    this.mapper = mapper;
    this.userService = userService;
  }

  public PageResponse<PlaylistResponse> list(PageParams params) {
    return toPage(playlistRepository.findAll(params.toPageable(NEWEST_FIRST)));
  }

  /** The caller is expected to have checked that the user exists. */
  public PageResponse<PlaylistResponse> listOfUser(Long userId, PageParams params) {
    return toPage(playlistRepository.findByOwnerId(userId, params.toPageable(NEWEST_FIRST)));
  }

  public PlaylistResponse get(Long playlistId) {
    return toResponse(find(playlistId));
  }

  /** One playlist as a response, with its owner looked up in the user module. */
  PlaylistResponse toResponse(PlaylistEntity playlist) {
    Map<Long, UserRef> owners = userService.refs(ownerIdsOf(Set.of(playlist)));
    return mapper.toResponse(playlist, owners.get(playlist.getOwnerId()));
  }

  /** For other modules: throws PLAYLIST_NOT_FOUND unless the playlist exists. */
  public void requireExists(Long playlistId) {
    if (!playlistRepository.existsById(playlistId)) throw notFound();
  }

  /** The one place that turns a missing playlist into PLAYLIST_NOT_FOUND. */
  PlaylistEntity find(Long playlistId) {
    return playlistRepository.findById(playlistId).orElseThrow(PlaylistQueryService::notFound);
  }

  /** The page's owners are looked up together, not one query per playlist. */
  private PageResponse<PlaylistResponse> toPage(Page<PlaylistEntity> page) {
    Map<Long, UserRef> owners = userService.refs(ownerIdsOf(page.getContent()));
    return PageResponse.from(
        page, playlist -> mapper.toResponse(playlist, owners.get(playlist.getOwnerId())));
  }

  private static Set<Long> ownerIdsOf(Collection<PlaylistEntity> playlists) {
    return playlists.stream()
        .map(PlaylistEntity::getOwnerId)
        .filter(Objects::nonNull)
        .collect(Collectors.toSet());
  }

  private static NotFoundException notFound() {
    return new NotFoundException(ErrorCode.PLAYLIST_NOT_FOUND, "The playlist was not found.");
  }

  public List<Long> idsAfter(long after, int limit) {
    return playlistRepository.findIdsAfter(after, Limit.of(limit));
  }
}
