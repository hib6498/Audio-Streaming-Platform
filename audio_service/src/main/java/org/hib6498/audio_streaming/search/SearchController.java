package org.hib6498.audio_streaming.search;

import java.util.List;
import org.hib6498.audio_streaming.security.AuthenticatedUser;
import org.hib6498.audio_streaming.user.UserSearchResult;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class SearchController {
  private final SearchService searchService;
  private final SearchRateLimiter rateLimiter;

  public SearchController(SearchService searchService, SearchRateLimiter rateLimiter) {
    this.searchService = searchService;
    this.rateLimiter = rateLimiter;
  }

  /** Returns usernames, which people log in with, so this must never become a public endpoint. */
  @GetMapping("/search/users")
  public List<UserSearchResult> users(
      @AuthenticationPrincipal AuthenticatedUser caller, @RequestParam String q) {
    rateLimiter.acquire(caller.userId());
    return searchService.users(q);
  }
}
