package org.hib6498.audio_streaming.track;

import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import org.hib6498.audio_streaming.api.PageParams;
import org.hib6498.audio_streaming.api.PageResponse;
import org.hib6498.audio_streaming.cache.Generation;
import org.hib6498.audio_streaming.cache.ResponseCache;
import org.hib6498.audio_streaming.exceptions.ApiException;
import org.hib6498.audio_streaming.exceptions.ErrorCode;
import org.hib6498.audio_streaming.ratelimit.AudioLimits;
import org.hib6498.audio_streaming.security.AuthenticatedUser;
import org.hib6498.audio_streaming.track.domain.TrackStatus;
import org.hib6498.audio_streaming.track.dtos.StreamUrlResponse;
import org.hib6498.audio_streaming.track.dtos.TrackResponse;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.core.type.TypeReference;

@RestController
public class TrackQueryController {
  private static final Duration TTL = Duration.ofSeconds(60);

  private final TrackQueryService trackQueryService;
  private final AudioLimits limits;
  private final ResponseCache cache;

  public TrackQueryController(
      TrackQueryService trackQueryService, AudioLimits limits, ResponseCache cache) {
    this.cache = cache;
    this.limits = limits;
    this.trackQueryService = trackQueryService;
  }

  @GetMapping("/tracks")
  public PageResponse<TrackResponse> list(
      @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
    PageParams params = PageParams.of(page, size);
    return cache.getPage(
        "tracks",
        "",
        params.page(),
        params.size(),
        TTL,
        Set.of(Generation.TRACKS),
        new TypeReference<PageResponse<TrackResponse>>() {},
        () -> trackQueryService.listReady(params));
  }

  @GetMapping(value = "/tracks", params = "ids")
  public List<TrackResponse> byIds(
      @RequestParam List<Long> ids, @AuthenticationPrincipal AuthenticatedUser principal) {
    if (ids.size() > PageParams.MAX_SIZE) {
      throw new ApiException(
          ErrorCode.MALFORMED_REQUEST, "'ids' takes at most " + PageParams.MAX_SIZE + " values.");
    }
    return trackQueryService.readyByIds(ids, callerId(principal));
  }

  @GetMapping("/tracks/{trackId}")
  public TrackResponse get(
      @PathVariable Long trackId, @AuthenticationPrincipal AuthenticatedUser principal) {
    return trackQueryService.get(trackId, callerId(principal));
  }

  @GetMapping("/tracks/{trackId}/stream-url")
  public ResponseEntity<StreamUrlResponse> streamUrl(
      @PathVariable Long trackId,
      @AuthenticationPrincipal AuthenticatedUser principal,
      HttpServletRequest request) {
    limits.streamUrl(callerId(principal), request.getRemoteAddr());
    // a signed link, valid for a short time and for whoever holds it: no cache may keep it
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .body(trackQueryService.streamUrl(trackId, callerId(principal)));
  }

  @GetMapping("/me/tracks")
  public PageResponse<TrackResponse> mine(
      @RequestParam(required = false) TrackStatus status,
      @RequestParam(required = false) Integer page,
      @RequestParam(required = false) Integer size,
      @AuthenticationPrincipal AuthenticatedUser principal) {
    return trackQueryService.listOwn(principal.userId(), status, PageParams.of(page, size));
  }

  /** Public endpoints also serve anonymous callers, for whom there is no principal. */
  private static Long callerId(AuthenticatedUser principal) {
    return principal == null ? null : principal.userId();
  }
}
