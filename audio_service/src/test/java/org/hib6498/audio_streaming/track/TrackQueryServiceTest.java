package org.hib6498.audio_streaming.track;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.net.URL;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.hib6498.audio_streaming.api.ApiPaths;
import org.hib6498.audio_streaming.api.PageParams;
import org.hib6498.audio_streaming.api.PageResponse;
import org.hib6498.audio_streaming.domain.DomainException;
import org.hib6498.audio_streaming.exceptions.ApiException;
import org.hib6498.audio_streaming.exceptions.ErrorCode;
import org.hib6498.audio_streaming.store.ObjectStorage;
import org.hib6498.audio_streaming.store.SignedUrl;
import org.hib6498.audio_streaming.store.StorageKey;
import org.hib6498.audio_streaming.track.domain.TrackNotReadyException;
import org.hib6498.audio_streaming.track.domain.TrackNotVisibleException;
import org.hib6498.audio_streaming.track.domain.TrackStatus;
import org.hib6498.audio_streaming.track.dtos.StreamUrlResponse;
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

/**
 * Plain unit tests. Entities are never passed to assertThat: their Lombok toString() is circular,
 * and in the list tests a feature points at its track, so a track's own feature list stays null.
 */
@ExtendWith(MockitoExtension.class)
class TrackQueryServiceTest {

  private static final long TRACK_ID = 42L;
  private static final long OWNER_ID = 7L;
  private static final long OTHER_ID = 8L;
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
    // The user module answers for any id: this test is about tracks, not about users.
    lenient().when(userService.refs(any())).thenAnswer(call -> refsFor(call.getArgument(0)));
  }

  private static Map<Long, UserRef> refsFor(Collection<Long> ids) {
    Map<Long, UserRef> refs = new HashMap<>();
    for (Long id : ids)
      refs.put(id, new UserRef(id, "User " + id, "/api/v1/users/" + id + "/avatar"));
    return refs;
  }

  // ---------------------------------------------------------------- GET /tracks

  @Test
  void the_public_list_asks_for_ready_tracks_newest_first_with_the_id_as_tie_breaker() {
    when(trackRepository.findByTrackStatus(eq(TrackStatus.READY), any()))
        .thenReturn(new PageImpl<>(List.of()));

    service.listReady(new PageParams(2, 5));

    ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
    verify(trackRepository).findByTrackStatus(eq(TrackStatus.READY), captor.capture());
    assertThat(captor.getValue().getPageNumber()).isEqualTo(2);
    assertThat(captor.getValue().getPageSize()).isEqualTo(5);
    assertThat(captor.getValue().getSort())
        .isEqualTo(Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("trackId")));
  }

  @Test
  void an_empty_page_loads_no_artists() {
    when(trackRepository.findByTrackStatus(eq(TrackStatus.READY), any()))
        .thenReturn(new PageImpl<>(List.of()));

    PageResponse<TrackResponse> response = service.listReady(new PageParams(0, 20));

    assertThat(response.items()).isEmpty();
    assertThat(response.totalItems()).isZero();
    verifyNoInteractions(trackUserRepository);
  }

  @Test
  void the_page_maps_each_track_with_its_own_artists_and_keeps_the_envelope() {
    TrackEntity first = track(1L, TrackStatus.READY);
    TrackEntity second = track(2L, TrackStatus.READY);
    Page<TrackEntity> page = new PageImpl<>(List.of(first, second), PageRequest.of(0, 2), 5);
    when(trackRepository.findByTrackStatus(eq(TrackStatus.READY), any())).thenReturn(page);
    when(trackUserRepository.findByTrackIds(List.of(1L, 2L)))
        .thenReturn(
            List.of(
                row(first, 7, TrackRole.OWNER),
                row(first, 9, TrackRole.FEATURE),
                row(second, 8, TrackRole.OWNER)));

    PageResponse<TrackResponse> response = service.listReady(new PageParams(0, 2));

    assertThat(response.totalItems()).isEqualTo(5);
    assertThat(response.totalPages()).isEqualTo(3);
    assertThat(response.items()).extracting(TrackResponse::trackId).containsExactly(1L, 2L);
    assertThat(response.items().get(0).owner().userId()).isEqualTo(7L);
    assertThat(response.items().get(0).featuredArtists()).hasSize(1);
    assertThat(response.items().get(1).owner().userId()).isEqualTo(8L);
    assertThat(response.items().get(1).featuredArtists()).isEmpty();
  }

  // ---------------------------------------------------------------- GET /me/tracks

  @Test
  void my_tracks_without_a_filter_cover_every_status() {
    TrackEntity failed = track(1L, TrackStatus.FAILED).setFailureReason("bad input");
    when(trackRepository.findOwnedBy(eq(OWNER_ID), any()))
        .thenReturn(new PageImpl<>(List.of(failed)));
    when(trackUserRepository.findByTrackIds(List.of(1L)))
        .thenReturn(List.of(row(failed, OWNER_ID, TrackRole.OWNER)));

    PageResponse<TrackResponse> response = service.listOwn(OWNER_ID, null, new PageParams(0, 20));

    assertThat(response.items()).hasSize(1);
    assertThat(response.items().get(0).status()).isEqualTo(TrackStatus.FAILED);
    assertThat(response.items().get(0).failureReason()).isEqualTo("bad input");
  }

  @Test
  void my_tracks_with_a_filter_ask_for_that_status_only() {
    when(trackRepository.findOwnedByWithStatus(eq(OWNER_ID), eq(TrackStatus.ENCODING), any()))
        .thenReturn(new PageImpl<>(List.of()));

    service.listOwn(OWNER_ID, TrackStatus.ENCODING, new PageParams(0, 20));

    verify(trackRepository).findOwnedByWithStatus(eq(OWNER_ID), eq(TrackStatus.ENCODING), any());
  }

  // ---------------------------------------------------------------- GET /tracks/{id}

  @Test
  void a_ready_track_is_visible_to_anyone_including_anonymous() {
    TrackEntity track = withOwner(track(TRACK_ID, TrackStatus.READY));
    when(trackRepository.findByIdWithFeatures(TRACK_ID)).thenReturn(Optional.of(track));

    assertThat(service.get(TRACK_ID, null).trackId()).isEqualTo(TRACK_ID);
    assertThat(service.get(TRACK_ID, OTHER_ID).trackId()).isEqualTo(TRACK_ID);
    assertThat(service.get(TRACK_ID, OWNER_ID).trackId()).isEqualTo(TRACK_ID);
  }

  @Test
  void a_track_that_is_not_ready_is_visible_to_its_owner_with_its_status() {
    TrackEntity track = withOwner(track(TRACK_ID, TrackStatus.ENCODING));
    when(trackRepository.findByIdWithFeatures(TRACK_ID)).thenReturn(Optional.of(track));

    assertThat(service.get(TRACK_ID, OWNER_ID).status()).isEqualTo(TrackStatus.ENCODING);
  }

  @Test
  void a_track_that_is_not_ready_is_not_found_for_everyone_else() {
    for (TrackStatus status :
        List.of(TrackStatus.DRAFT, TrackStatus.ENCODING, TrackStatus.FAILED)) {
      TrackEntity track = withOwner(track(TRACK_ID, status));
      when(trackRepository.findByIdWithFeatures(TRACK_ID)).thenReturn(Optional.of(track));

      assertThat(codeOf(() -> service.get(TRACK_ID, null))).isEqualTo(ErrorCode.TRACK_NOT_FOUND);
      assertThat(codeOf(() -> service.get(TRACK_ID, OTHER_ID)))
          .isEqualTo(ErrorCode.TRACK_NOT_FOUND);
    }
  }

  @Test
  void a_missing_track_is_not_found() {
    when(trackRepository.findByIdWithFeatures(TRACK_ID)).thenReturn(Optional.empty());

    assertThat(codeOf(() -> service.get(TRACK_ID, OWNER_ID))).isEqualTo(ErrorCode.TRACK_NOT_FOUND);
  }

  @Test
  void the_failure_reason_reaches_the_owner_and_nobody_else() {
    TrackEntity track =
        withOwner(track(TRACK_ID, TrackStatus.FAILED).setFailureReason("corrupt file"));
    when(trackRepository.findByIdWithFeatures(TRACK_ID)).thenReturn(Optional.of(track));

    assertThat(service.get(TRACK_ID, OWNER_ID).failureReason()).isEqualTo("corrupt file");
    assertThat(codeOf(() -> service.get(TRACK_ID, OTHER_ID))).isEqualTo(ErrorCode.TRACK_NOT_FOUND);
  }

  // ---------------------------------------------------------------- stream-url

  @Test
  void a_ready_track_gets_a_signed_url_even_for_an_anonymous_caller() throws Exception {
    TrackEntity track = withOwner(track(TRACK_ID, TrackStatus.READY));
    track.setStreamKey("tracks/42/audio.ogg");
    when(trackRepository.findByIdWithFeatures(TRACK_ID)).thenReturn(Optional.of(track));
    Instant expiresAt = Instant.parse("2026-12-01T10:35:30Z");
    when(objectStorage.createDownloadUrl(
            StorageKey.tracks("tracks/42/audio.ogg"), Duration.ofMinutes(20)))
        .thenReturn(new SignedUrl(new URL("http://localhost:3900/music-store/signed"), expiresAt));

    StreamUrlResponse response = service.streamUrl(TRACK_ID, null);

    assertThat(response.url()).isEqualTo("http://localhost:3900/music-store/signed");
    assertThat(response.expiresAt()).isEqualTo(expiresAt);
  }

  @Test
  void the_owner_of_a_track_that_is_not_ready_gets_409_and_no_url() {
    for (TrackStatus status :
        List.of(TrackStatus.DRAFT, TrackStatus.ENCODING, TrackStatus.FAILED)) {
      TrackEntity track = withOwner(track(TRACK_ID, status));
      when(trackRepository.findByIdWithFeatures(TRACK_ID)).thenReturn(Optional.of(track));

      assertThatThrownBy(() -> service.streamUrl(TRACK_ID, OWNER_ID))
          .isInstanceOf(TrackNotReadyException.class);
    }
    verifyNoInteractions(objectStorage);
  }

  @Test
  void everyone_else_asking_for_a_track_that_is_not_ready_gets_404_and_no_url() {
    TrackEntity track = withOwner(track(TRACK_ID, TrackStatus.ENCODING));
    when(trackRepository.findByIdWithFeatures(TRACK_ID)).thenReturn(Optional.of(track));

    assertThat(codeOf(() -> service.streamUrl(TRACK_ID, null)))
        .isEqualTo(ErrorCode.TRACK_NOT_FOUND);
    assertThat(codeOf(() -> service.streamUrl(TRACK_ID, OTHER_ID)))
        .isEqualTo(ErrorCode.TRACK_NOT_FOUND);
    verifyNoInteractions(objectStorage);
  }

  @Test
  void a_missing_track_has_no_stream_url() {
    when(trackRepository.findByIdWithFeatures(TRACK_ID)).thenReturn(Optional.empty());

    assertThat(codeOf(() -> service.streamUrl(TRACK_ID, OWNER_ID)))
        .isEqualTo(ErrorCode.TRACK_NOT_FOUND);
  }

  @Test
  void a_ready_track_without_a_stream_key_is_an_internal_error_not_a_bad_url() {
    TrackEntity track = withOwner(track(TRACK_ID, TrackStatus.READY));
    when(trackRepository.findByIdWithFeatures(TRACK_ID)).thenReturn(Optional.of(track));

    assertThatThrownBy(() -> service.streamUrl(TRACK_ID, OWNER_ID))
        .isInstanceOf(IllegalStateException.class);
    verifyNoInteractions(objectStorage);
  }

  // ---------------------------------------------------------------- for other modules

  @Test
  void a_playlist_may_only_take_a_track_that_is_visible_and_ready() {
    TrackEntity ready = withOwner(track(TRACK_ID, TrackStatus.READY));
    when(trackRepository.findByIdWithFeatures(TRACK_ID)).thenReturn(Optional.of(ready));
    service.requireReadyFor(TRACK_ID, OTHER_ID); // published: anyone may use it

    TrackEntity encoding = withOwner(track(TRACK_ID, TrackStatus.ENCODING));
    when(trackRepository.findByIdWithFeatures(TRACK_ID)).thenReturn(Optional.of(encoding));
    assertThatThrownBy(() -> service.requireReadyFor(TRACK_ID, OWNER_ID))
        .isInstanceOf(TrackNotReadyException.class); // the owner sees it, but it cannot play
    assertThatThrownBy(() -> service.requireReadyFor(TRACK_ID, OTHER_ID))
        .isInstanceOf(TrackNotVisibleException.class); // everyone else does not know it exists
  }

  @Test
  void a_page_of_ids_keeps_its_order_and_total_and_skips_tracks_that_are_gone() {
    TrackEntity first = track(1L, TrackStatus.READY);
    TrackEntity third = track(3L, TrackStatus.READY);
    Page<Long> ids = new PageImpl<>(List.of(3L, 2L, 1L), PageRequest.of(1, 3), 9);
    when(trackRepository.findAllById(List.of(3L, 2L, 1L))).thenReturn(List.of(first, third));
    when(trackUserRepository.findByTrackIds(List.of(3L, 1L)))
        .thenReturn(List.of(row(first, 7, TrackRole.OWNER), row(third, 8, TrackRole.OWNER)));

    PageResponse<TrackResponse> response = service.byIds(ids, null);

    assertThat(response.items()).extracting(TrackResponse::trackId).containsExactly(3L, 1L);
    assertThat(response.page()).isEqualTo(1);
    assertThat(response.totalItems()).isEqualTo(9);
    assertThat(response.items().get(0).owner().userId()).isEqualTo(8L);
  }

  @Test
  void one_track_as_a_response_looks_its_artists_up_in_the_user_module() {
    TrackEntity track = withOwner(track(TRACK_ID, TrackStatus.READY));

    TrackResponse response = service.toResponse(track, null);

    assertThat(response.owner()).isEqualTo(new UserRef(7L, "User 7", "/api/v1/users/7/avatar"));
    verify(userService).refs(java.util.Set.of(OWNER_ID));
  }

  // ---------------------------------------------------------------- helpers

  private static ErrorCode codeOf(Runnable call) {
    try {
      call.run();
    } catch (ApiException e) {
      return e.getCode();
    } catch (DomainException e) {
      return ErrorCode.valueOf(e.code());
    }
    throw new AssertionError("expected an ApiException or a DomainException");
  }

  private static TrackEntity track(long id, TrackStatus status) {
    return new TrackEntity()
        .setTrackId(id)
        .setTitle("Track " + id)
        .setTrackStatus(status)
        .setCreatedAt(Timestamp.from(CREATED));
  }

  /** For the single-track tests: the owner's row hangs off the track itself. */
  private static TrackEntity withOwner(TrackEntity track) {
    return track.setFeatures(List.of(TrackUserEntity.of(track, OWNER_ID, TrackRole.OWNER)));
  }

  /** For the list tests: the row points at its track, as the batch query returns it. */
  private static TrackUserEntity row(TrackEntity track, long userId, TrackRole role) {
    return TrackUserEntity.of(track, userId, role);
  }

  @Test
  void asking_by_id_returns_only_published_tracks_in_the_order_asked() {
    List<TrackEntity> stored =
        List.of(
            TrackFixtures.owned(1L, TrackStatus.READY),
            TrackFixtures.owned(2L, TrackStatus.DRAFT),
            TrackFixtures.owned(3L, TrackStatus.READY));
    stored.forEach(track -> track.setCreatedAt(Timestamp.from(CREATED)));
    when(trackRepository.findAllById(List.of(3L, 1L, 2L))).thenReturn(stored);
    when(trackUserRepository.findByTrackIds(List.of(1L, 3L)))
        .thenReturn(
            List.of(stored.get(0).getFeatures().get(0), stored.get(2).getFeatures().get(0)));

    assertThat(service.readyByIds(List.of(3L, 1L, 2L), TrackFixtures.OWNER_ID))
        .extracting(TrackResponse::trackId)
        .containsExactly(3L, 1L);
  }
}
