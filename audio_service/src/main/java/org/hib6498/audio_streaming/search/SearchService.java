package org.hib6498.audio_streaming.search;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.hib6498.audio_streaming.api.PageParams;
import org.hib6498.audio_streaming.api.PageResponse;
import org.hib6498.audio_streaming.track.TrackQueryService;
import org.hib6498.audio_streaming.track.dtos.TrackResponse;
import org.hib6498.audio_streaming.user.UserRef;
import org.hib6498.audio_streaming.user.UserSearchResult;
import org.hib6498.audio_streaming.user.UserService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class SearchService {
  static final int USER_LIMIT = 8;
  static final int SUGGESTION_LIMIT = 5;

  private final SearchQueries queries;
  private final UserService userService;
  private final TrackQueryService trackQueryService;

  public SearchService(
      SearchQueries queries, UserService userService, TrackQueryService trackQueryService) {
    this.queries = queries;
    this.userService = userService;
    this.trackQueryService = trackQueryService;
  }

  public List<UserSearchResult> users(String query) {
    SearchTerm term = SearchTerm.parse(query);
    List<Long> ids =
        term.byUsername()
            ? queries.userIdsByUsername(term.text(), USER_LIMIT)
            : queries.userIdsByName(term.text(), USER_LIMIT);
    return userService.searchResults(ids);
  }

  /** The preview shown while typing: a few of each, and nothing is counted. */
  public SearchSuggestions suggest(String query) {
    String term = SearchTerm.plain(query).text();
    Page<Long> trackIds = new PageImpl<>(slice(queries.trackIds(term), 0, SUGGESTION_LIMIT));
    return new SearchSuggestions(
        trackQueryService.byIds(trackIds, null).items(),
        artistRefs(slice(queries.artistIds(term), 0, SUGGESTION_LIMIT)));
  }

  public PageResponse<TrackResponse> tracks(String query, PageParams params) {
    String term = SearchTerm.plain(query).text();
    // The query orders itself, so the page must not add a sort of its own.
    var pageable = params.toPageable(Sort.unsorted());
    List<Long> all = queries.trackIds(term);
    Page<Long> ids =
        new PageImpl<>(
            slice(all, pageable.getOffset(), pageable.getPageSize()), pageable, all.size());
    return trackQueryService.byIds(ids, null);
  }

  public PageResponse<UserRef> artists(String query, PageParams params) {
    String term = SearchTerm.plain(query).text();
    var pageable = params.toPageable(Sort.unsorted());
    List<Long> all = queries.artistIds(term);
    List<Long> found = slice(all, pageable.getOffset(), pageable.getPageSize());
    Page<Long> ids = new PageImpl<>(found, pageable, all.size());
    Map<Long, UserRef> refs = userService.refs(found);
    return PageResponse.from(ids, refs::get);
  }

  private static List<Long> slice(List<Long> all, long offset, int size) {
    int from = (int) Math.min(offset, all.size());
    return all.subList(from, Math.min(from + size, all.size()));
  }

  private List<UserRef> artistRefs(List<Long> ids) {
    Map<Long, UserRef> refs = userService.refs(ids);
    return ids.stream().map(refs::get).filter(Objects::nonNull).toList();
  }
}
