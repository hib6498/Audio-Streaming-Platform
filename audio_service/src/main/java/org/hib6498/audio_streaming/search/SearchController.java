package org.hib6498.audio_streaming.search;

import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import org.hib6498.audio_streaming.api.PageParams;
import org.hib6498.audio_streaming.api.PageResponse;
import org.hib6498.audio_streaming.cache.Generation;
import org.hib6498.audio_streaming.cache.ResponseCache;
import org.hib6498.audio_streaming.ratelimit.AudioLimits;
import org.hib6498.audio_streaming.security.AuthenticatedUser;
import org.hib6498.audio_streaming.track.dtos.TrackResponse;
import org.hib6498.audio_streaming.user.UserRef;
import org.hib6498.audio_streaming.user.UserSearchResult;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.core.type.TypeReference;

@RestController
public class SearchController {
  // shorter for the preview: it is asked for on every pause in typing, so most keys are seen once
  private static final Duration SUGGESTION_TTL = Duration.ofSeconds(30);
  private static final Duration TTL = Duration.ofSeconds(60);

  private final SearchService searchService;
  private final AudioLimits limits;
  private final ResponseCache cache;

  public SearchController(SearchService searchService, AudioLimits limits, ResponseCache cache) {
    this.cache = cache;
    this.searchService = searchService;
    this.limits = limits;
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
    // the term as the search itself reads it, so "Love " and "love" share an entry
    return cache.get(
        "search-suggest",
        SearchTerm.plain(q).text(),
        SUGGESTION_TTL,
        Set.of(Generation.TRACKS),
        new TypeReference<SearchSuggestions>() {},
        () -> searchService.suggest(q));
  }

  @GetMapping("/search/tracks")
  public PageResponse<TrackResponse> tracks(
      @AuthenticationPrincipal AuthenticatedUser caller,
      HttpServletRequest request,
      @RequestParam String q,
      @RequestParam(required = false) Integer page,
      @RequestParam(required = false) Integer size) {
    limit(caller, request);
    PageParams params = PageParams.of(page, size);
    return cache.getPage(
        "search-tracks",
        SearchTerm.plain(q).text(),
        params.page(),
        params.size(),
        TTL,
        Set.of(Generation.TRACKS),
        new TypeReference<PageResponse<TrackResponse>>() {},
        () -> searchService.tracks(q, params));
  }

  @GetMapping("/search/artists")
  public PageResponse<UserRef> artists(
      @AuthenticationPrincipal AuthenticatedUser caller,
      HttpServletRequest request,
      @RequestParam String q,
      @RequestParam(required = false) Integer page,
      @RequestParam(required = false) Integer size) {
    limit(caller, request);
    PageParams params = PageParams.of(page, size);
    return cache.getPage(
        "search-artists",
        SearchTerm.plain(q).text(),
        params.page(),
        params.size(),
        TTL,
        Set.of(Generation.TRACKS),
        new TypeReference<PageResponse<UserRef>>() {},
        () -> searchService.artists(q, params));
  }

  private void limit(AuthenticatedUser caller, HttpServletRequest request) {
    limits.search(caller == null ? null : caller.userId(), request.getRemoteAddr());
  }
}
