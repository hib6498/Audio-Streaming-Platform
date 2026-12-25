package org.hib6498.audio_streaming.search;

import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.hib6498.audio_streaming.api.PageParams;
import org.hib6498.audio_streaming.api.PageResponse;
import org.hib6498.audio_streaming.security.AuthenticatedUser;
import org.hib6498.audio_streaming.track.dtos.TrackResponse;
import org.hib6498.audio_streaming.user.UserRef;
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
      @AuthenticationPrincipal AuthenticatedUser caller,
      HttpServletRequest request,
      @RequestParam String q) {
    limit(caller, request);
    return searchService.users(q);
  }

  @GetMapping("/search/suggest")
  public SearchSuggestions suggest(
      @AuthenticationPrincipal AuthenticatedUser caller,
      HttpServletRequest request,
      @RequestParam String q) {
    limit(caller, request);
    return searchService.suggest(q);
  }

  @GetMapping("/search/tracks")
  public PageResponse<TrackResponse> tracks(
      @AuthenticationPrincipal AuthenticatedUser caller,
      HttpServletRequest request,
      @RequestParam String q,
      @RequestParam(required = false) Integer page,
      @RequestParam(required = false) Integer size) {
    limit(caller, request);
    return searchService.tracks(q, PageParams.of(page, size));
  }

  @GetMapping("/search/artists")
  public PageResponse<UserRef> artists(
      @AuthenticationPrincipal AuthenticatedUser caller,
      HttpServletRequest request,
      @RequestParam String q,
      @RequestParam(required = false) Integer page,
      @RequestParam(required = false) Integer size) {
    limit(caller, request);
    return searchService.artists(q, PageParams.of(page, size));
  }

  // Behind a proxy, getRemoteAddr is the caller's only if forwarded headers are trusted
  // (server.forward-headers-strategy). Reading X-Forwarded-For here would let anyone fake it.
  private void limit(AuthenticatedUser caller, HttpServletRequest request) {
    rateLimiter.acquire(
        caller != null ? "user:" + caller.userId() : "ip:" + request.getRemoteAddr());
  }
}
