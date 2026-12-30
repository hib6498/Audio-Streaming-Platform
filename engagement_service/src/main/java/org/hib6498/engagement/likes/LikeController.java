package org.hib6498.engagement.likes;

import org.hib6498.engagement.api.PageParams;
import org.hib6498.engagement.api.PageResponse;
import org.hib6498.engagement.ratelimit.EngagementLimits;
import org.hib6498.engagement.security.AuthenticatedUser;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class LikeController {
  private final LikeService likes;
  private final EngagementLimits limits;

  public LikeController(LikeService likes, EngagementLimits limits) {
    this.likes = likes;
    this.limits = limits;
  }

  @PutMapping("/tracks/{trackId}/like")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void like(
      @PathVariable long trackId, @AuthenticationPrincipal AuthenticatedUser principal) {
    limits.like(principal.userId());
    likes.like(principal.userId(), trackId);
  }

  @DeleteMapping("/tracks/{trackId}/like")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void unlike(
      @PathVariable long trackId, @AuthenticationPrincipal AuthenticatedUser principal) {
    limits.like(principal.userId());
    likes.unlike(principal.userId(), trackId);
  }

  @GetMapping("/me/likes")
  public PageResponse<Long> mine(
      @RequestParam(required = false) Integer page,
      @RequestParam(required = false) Integer size,
      @AuthenticationPrincipal AuthenticatedUser principal) {
    return likes.likedTracks(principal.userId(), PageParams.of(page, size));
  }
}
