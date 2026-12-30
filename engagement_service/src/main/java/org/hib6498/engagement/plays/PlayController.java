package org.hib6498.engagement.plays;

import jakarta.servlet.http.HttpServletRequest;
import org.hib6498.engagement.api.PageParams;
import org.hib6498.engagement.api.PageResponse;
import org.hib6498.engagement.exceptions.ApiException;
import org.hib6498.engagement.exceptions.ErrorCode;
import org.hib6498.engagement.ratelimit.EngagementLimits;
import org.hib6498.engagement.security.AuthenticatedUser;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PlayController {
  private final PlayService plays;
  private final EngagementLimits limits;

  public PlayController(PlayService plays, EngagementLimits limits) {
    this.plays = plays;
    this.limits = limits;
  }

  @PostMapping("/plays")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void record(
      @RequestBody PlayRequest play,
      @AuthenticationPrincipal AuthenticatedUser principal,
      HttpServletRequest request) {
    if (play.trackId() == null || play.playId() == null) {
      throw new ApiException(ErrorCode.VALIDATION_FAILED, "'trackId' and 'playId' are required.");
    }
    Long userId = principal == null ? null : principal.userId();
    limits.play(userId, request.getRemoteAddr(), play.trackId());
    plays.record(userId, play.trackId(), play.playId());
  }

  @GetMapping("/me/recently-played")
  public PageResponse<Long> recentlyPlayed(
      @RequestParam(required = false) Integer page,
      @RequestParam(required = false) Integer size,
      @AuthenticationPrincipal AuthenticatedUser principal) {
    return plays.recentlyPlayed(principal.userId(), PageParams.of(page, size));
  }
}
