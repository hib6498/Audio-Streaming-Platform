package org.hib6498.audio_streaming.search;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import org.hib6498.audio_streaming.api.PageParams;
import org.hib6498.audio_streaming.api.PageResponse;
import org.hib6498.audio_streaming.track.TrackQueryService;
import org.hib6498.audio_streaming.user.UserRef;
import org.hib6498.audio_streaming.user.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class SearchServiceTest {
  private final SearchQueries queries = mock(SearchQueries.class);
  private final UserService users = mock(UserService.class);
  private final SearchService service =
      new SearchService(queries, users, mock(TrackQueryService.class));

  @BeforeEach
  void threeArtistsMatch() {
    when(queries.artistIds("ada")).thenReturn(List.of(1L, 2L, 3L));
    when(users.refs(any())).thenReturn(Map.of(1L, ref(1L), 2L, ref(2L), 3L, ref(3L)));
  }

  private static UserRef ref(long id) {
    return new UserRef(id, "Ada " + id, "");
  }

  @Test
  void a_page_is_cut_from_all_the_matches_and_reports_their_number() {
    PageResponse<UserRef> second = service.artists("ada", PageParams.of(1, 2));

    assertThat(second.items()).extracting(UserRef::userId).containsExactly(3L);
    assertThat(second.totalItems()).isEqualTo(3);
    assertThat(second.totalPages()).isEqualTo(2);
  }

  @Test
  void a_page_past_the_end_is_empty_but_still_reports_the_total() {
    PageResponse<UserRef> far = service.artists("ada", PageParams.of(9, 2));

    assertThat(far.items()).isEmpty();
    assertThat(far.totalItems()).isEqualTo(3);
  }
}
