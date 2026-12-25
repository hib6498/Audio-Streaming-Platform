package org.hib6498.audio_streaming.search;

import java.util.List;
import org.hib6498.audio_streaming.user.UserSearchResult;
import org.hib6498.audio_streaming.user.UserService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class SearchService {
  static final int USER_LIMIT = 8;

  private final SearchQueries queries;
  private final UserService userService;

  public SearchService(SearchQueries queries, UserService userService) {
    this.queries = queries;
    this.userService = userService;
  }

  public List<UserSearchResult> users(String query) {
    SearchTerm term = SearchTerm.parse(query);
    List<Long> ids =
        term.byUsername()
            ? queries.userIdsByUsername(term.text(), USER_LIMIT)
            : queries.userIdsByName(term.text(), USER_LIMIT);
    return userService.searchResults(ids);
  }
}
