package org.hib6498.audio_streaming.user;

import org.hib6498.audio_streaming.api.ApiPaths;
import org.hib6498.audio_streaming.api.PageParams;
import org.hib6498.audio_streaming.api.PageResponse;
import org.hib6498.audio_streaming.exceptions.ErrorCode;
import org.hib6498.audio_streaming.exceptions.NotFoundException;
import org.hib6498.audio_streaming.playlist.PlaylistQueryService;
import org.hib6498.audio_streaming.playlist.dtos.PlaylistResponse;
import org.hib6498.audio_streaming.track.TrackQueryService;
import org.hib6498.audio_streaming.track.dtos.TrackResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The public pages about a user: who the artists are, and what one user made. */
@Service
@Transactional(readOnly = true)
public class UserQueryService {
  private static final Sort BY_NAME =
      Sort.by(Sort.Order.asc("displayName"), Sort.Order.asc("userId"));

  private final UserInfoRepository userInfoRepository;
  private final TrackQueryService trackQueryService;
  private final PlaylistQueryService playlistQueryService;
  private final ApiPaths paths;

  public UserQueryService(
      UserInfoRepository userInfoRepository,
      TrackQueryService trackQueryService,
      PlaylistQueryService playlistQueryService,
      ApiPaths paths) {
    this.userInfoRepository = userInfoRepository;
    this.trackQueryService = trackQueryService;
    this.playlistQueryService = playlistQueryService;
    this.paths = paths;
  }

  public PageResponse<UserRef> artists(PageParams params) {
    Page<UserInfoEntity> page =
        userInfoRepository.findArtistsOfReadyTracks(params.toPageable(BY_NAME));
    return PageResponse.from(page, user -> UserRef.from(user, paths));
  }

  public PageResponse<TrackResponse> tracksOf(Long userId, PageParams params) {
    requireExists(userId);
    return trackQueryService.listByArtist(userId, params);
  }

  public PageResponse<PlaylistResponse> playlistsOf(Long userId, PageParams params) {
    requireExists(userId);
    return playlistQueryService.listOfUser(userId, params);
  }

  private void requireExists(Long userId) {
    if (!userInfoRepository.existsById(userId)) {
      throw new NotFoundException(ErrorCode.USER_NOT_FOUND, "The user was not found.");
    }
  }
}
