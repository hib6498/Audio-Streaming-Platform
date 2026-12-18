package org.hib6498.audio_streaming.track;

import org.hib6498.audio_streaming.track.domain.TrackStatus;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.Duration;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.hib6498.audio_streaming.api.ApiPaths;
import org.hib6498.audio_streaming.api.PageParams;
import org.hib6498.audio_streaming.api.PageResponse;
import org.hib6498.audio_streaming.store.ObjectStorage;
import org.hib6498.audio_streaming.track.dtos.TrackResponse;
import org.hib6498.audio_streaming.user.UserRef;
import org.hib6498.audio_streaming.user.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/** The artist page, and that a failure reason never reaches an anonymous reader of a list. */
@ExtendWith(MockitoExtension.class)
class TrackQueryServiceArtistTest {

  private static final Instant CREATED = Instant.parse("2026-12-01T10:15:30Z");

  @Mock TrackRepository trackRepository;
  @Mock TrackUserRepository trackUserRepository;
  @Mock ObjectStorage objectStorage;
  @Mock UserService userService;

  TrackQueryService service;

  @BeforeEach
  void setUp() {
    service =
        new TrackQueryService(
            trackRepository,
            trackUserRepository,
            objectStorage,
            new TrackResponseMapper(new ApiPaths("/api/v1")),
            userService,
            Duration.ofMinutes(20));
    lenient()
        .when(userService.refs(any()))
        .thenAnswer(call -> refsFor(call.getArgument(0)));
  }

  private static Map<Long, UserRef> refsFor(Collection<Long> ids) {
    Map<Long, UserRef> refs = new HashMap<>();
    for (Long id : ids) {
      refs.put(id, new UserRef(id, "User " + id, "/api/v1/users/" + id + "/avatar"));
    }
    return refs;
  }

  private static TrackEntity track(long id) {
    return new TrackEntity()
        .setTrackId(id)
        .setTitle("Track " + id)
        .setTrackStatus(TrackStatus.READY)
        .setCreatedAt(Timestamp.from(CREATED));
  }

  private static TrackUserEntity row(TrackEntity track, long userId, TrackRole role) {
    return TrackUserEntity.of(track, userId, role);
  }

  @Test
  void an_artists_page_asks_for_ready_tracks_newest_first_with_the_id_as_tie_breaker() {
    when(trackRepository.findByArtistWithStatus(any(), any(), any(Pageable.class)))
        .thenReturn(new PageImpl<>(List.of()));

    service.listByArtist(7L, new PageParams(2, 5));

    ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
    verify(trackRepository).findByArtistWithStatus(eq(7L), eq(TrackStatus.READY), captor.capture());
    assertThat(captor.getValue().getPageNumber()).isEqualTo(2);
    assertThat(captor.getValue().getPageSize()).isEqualTo(5);
    assertThat(captor.getValue().getSort())
        .isEqualTo(Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("trackId")));
  }

  @Test
  void a_track_the_artist_is_only_featured_on_shows_the_real_owner_and_the_artist_as_featured() {
    TrackEntity track = track(1L);
    when(trackRepository.findByArtistWithStatus(any(), any(), any(Pageable.class)))
        .thenReturn(new PageImpl<>(List.of(track), PageRequest.of(0, 20), 1));
    when(trackUserRepository.findByTrackIds(List.of(1L)))
        .thenReturn(List.of(row(track, 9L, TrackRole.OWNER), row(track, 7L, TrackRole.FEATURE)));

    PageResponse<TrackResponse> response = service.listByArtist(7L, new PageParams(0, 20));

    assertThat(response.items()).hasSize(1);
    assertThat(response.items().get(0).owner().userId()).isEqualTo(9L);
    assertThat(response.items().get(0).featuredArtists())
        .extracting(u -> u.userId())
        .containsExactly(7L);
  }

  @Test
  void a_list_never_shows_a_failure_reason_to_an_anonymous_caller() {
    TrackEntity failed = track(1L).setTrackStatus(TrackStatus.FAILED).setFailureReason("secret");
    when(trackRepository.findByTrackStatus(any(), any(Pageable.class)))
        .thenReturn(new PageImpl<>(List.of(failed)));
    when(trackUserRepository.findByTrackIds(List.of(1L)))
        .thenReturn(List.of(row(failed, 9L, TrackRole.OWNER)));

    PageResponse<TrackResponse> response = service.listReady(new PageParams(0, 20));

    assertThat(response.items().get(0).failureReason()).isNull();
  }
}
