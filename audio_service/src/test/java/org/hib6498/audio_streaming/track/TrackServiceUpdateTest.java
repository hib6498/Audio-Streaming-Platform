package org.hib6498.audio_streaming.track;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.hib6498.audio_streaming.cache.ResponseCache;
import org.hib6498.audio_streaming.domain.InvalidInputException;
import org.hib6498.audio_streaming.domain.Issue;
import org.hib6498.audio_streaming.store.ObjectStorage;
import org.hib6498.audio_streaming.track.domain.TrackStatus;
import org.hib6498.audio_streaming.track.dtos.PatchTrackRequest;
import org.hib6498.audio_streaming.track.dtos.TrackResponse;
import org.hib6498.audio_streaming.user.UserService;
import org.hib6498.audio_streaming.utils.NoTransactions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import tools.jackson.databind.json.JsonMapper;

/**
 * The rules of PATCH /tracks/{id} for its owner. The patches are built from JSON, as the controller
 * receives them, because "absent" and "null" only differ there. Entities are never passed to
 * assertThat: their Lombok toString() is circular.
 */
@ExtendWith(MockitoExtension.class)
class TrackServiceUpdateTest {

  private static final long TRACK_ID = 10L;
  private static final long OWNER_ID = 1L;

  private final JsonMapper json = JsonMapper.builder().build();

  @Mock TrackRepository trackRepository;
  @Mock ObjectStorage objectStorage;
  @Mock UserService userService;
  @Mock TrackQueryService trackQueryService;
  final NoTransactions tx = new NoTransactions();
  @Mock ApplicationEventPublisher events;

  TrackService service;
  TrackEntity track;

  @BeforeEach
  void setUp() {
    service =
        new TrackService(
            trackRepository, objectStorage, userService, events, trackQueryService, tx.template(),
            mock(ResponseCache.class));
    track = trackOwnedBy(OWNER_ID);
    when(trackRepository.findByIdWithFeatures(TRACK_ID)).thenReturn(Optional.of(track));
  }

  // ---------------------------------------------------------------- what is applied

  @Test
  void a_title_only_patch_renames_and_leaves_the_artists_alone() {
    service.updateTrack(TRACK_ID, OWNER_ID, patch("{\"title\":\"  New title  \"}"));

    assertThat(track.getTitle()).isEqualTo("New title");
    assertThat(track.getFeatures()).hasSize(1);
    verifyNoInteractions(userService);
  }

  @Test
  void an_artists_only_patch_replaces_the_set_and_leaves_the_title_alone() {
    when(userService.resolveKnown(List.of(9L, 12L))).thenReturn(Set.of(9L, 12L));

    service.updateTrack(TRACK_ID, OWNER_ID, patch("{\"featuredArtistIds\":[9,12]}"));

    assertThat(track.getTitle()).isEqualTo("original");
    assertThat(roleOf(track, OWNER_ID)).isEqualTo(TrackRole.OWNER);
    assertThat(roleOf(track, 9L)).isEqualTo(TrackRole.FEATURE);
    assertThat(roleOf(track, 12L)).isEqualTo(TrackRole.FEATURE);
    assertThat(track.getFeatures()).hasSize(3);
  }

  @Test
  void an_empty_list_removes_every_featured_artist_and_the_owner_stays() {
    track.getFeatures().add(featureRow(9));

    service.updateTrack(TRACK_ID, OWNER_ID, patch("{\"featuredArtistIds\":[]}"));

    assertThat(track.getFeatures()).hasSize(1);
    assertThat(roleOf(track, OWNER_ID)).isEqualTo(TrackRole.OWNER);
    verifyNoInteractions(userService);
  }

  @Test
  void both_fields_can_change_in_one_patch() {
    when(userService.resolveKnown(List.of(9L))).thenReturn(Set.of(9L));

    service.updateTrack(TRACK_ID, OWNER_ID, patch("{\"title\":\"T\",\"featuredArtistIds\":[9]}"));

    assertThat(track.getTitle()).isEqualTo("T");
    assertThat(track.getFeatures()).hasSize(2);
  }

  @Test
  void the_same_id_twice_counts_once() {
    when(userService.resolveKnown(List.of(9L))).thenReturn(Set.of(9L));

    service.updateTrack(TRACK_ID, OWNER_ID, patch("{\"featuredArtistIds\":[9,9]}"));

    assertThat(track.getFeatures()).hasSize(2);
  }

  @Test
  void ten_artists_are_allowed() {
    List<Long> ids = List.of(2L, 3L, 4L, 5L, 6L, 7L, 8L, 9L, 10L, 11L);
    when(userService.resolveKnown(ids)).thenReturn(Set.copyOf(ids));

    service.updateTrack(
        TRACK_ID, OWNER_ID, patch("{\"featuredArtistIds\":[2,3,4,5,6,7,8,9,10,11]}"));

    assertThat(track.getFeatures()).hasSize(11);
  }

  @Test
  void a_title_of_exactly_255_characters_is_allowed() {
    service.updateTrack(TRACK_ID, OWNER_ID, patch("{\"title\":\"" + "x".repeat(255) + "\"}"));

    assertThat(track.getTitle()).hasSize(255);
  }

  // ---------------------------------------------------------------- the answer and the
  // transactions

  @Test
  void the_answer_is_the_track_as_it_now_is_built_for_the_caller() {
    TrackResponse answer = org.mockito.Mockito.mock(TrackResponse.class);
    when(trackQueryService.toResponse(track, OWNER_ID)).thenReturn(answer);

    TrackResponse result =
        service.updateTrack(TRACK_ID, OWNER_ID, patch("{\"title\":\"New title\"}"));

    assertThat(result).isSameAs(answer);
    assertThat(track.getTitle()).isEqualTo("New title");
  }

  @Test
  void the_users_are_looked_up_with_no_transaction_open() {
    when(userService.resolveKnown(List.of(9L)))
        .thenAnswer(call -> {
          assertThat(tx.isOpen()).as("a transaction is open during the lookup").isFalse();
          return Set.of(9L);
        });

    service.updateTrack(TRACK_ID, OWNER_ID, patch("{\"featuredArtistIds\":[9]}"));

    assertThat(tx.started()).as("one transaction to check, one to apply").isEqualTo(2);
    assertThat(tx.isOpen()).isFalse();
  }

  @Test
  void a_patch_that_needs_no_lookup_is_still_checked_and_applied_in_separate_transactions() {
    service.updateTrack(TRACK_ID, OWNER_ID, patch("{\"title\":\"T\"}"));

    assertThat(tx.started()).isEqualTo(2);
  }

  // ---------------------------------------------------------------- what is rejected

  @Test
  void a_patch_with_neither_field_is_422() {
    assertThat(fieldsRejected("{}")).containsExactly("body");
  }

  @Test
  void a_null_title_is_422_but_an_absent_one_is_fine() {
    assertThat(fieldsRejected("{\"title\":null}")).containsExactly("title");
  }

  @Test
  void a_blank_or_too_long_title_is_422() {
    assertThat(fieldsRejected("{\"title\":\"   \"}")).containsExactly("title");
    assertThat(fieldsRejected("{\"title\":\"" + "x".repeat(256) + "\"}")).containsExactly("title");
  }

  @Test
  void a_null_list_is_422_while_an_empty_one_is_the_way_to_clear() {
    assertThat(fieldsRejected("{\"featuredArtistIds\":null}")).containsExactly("featuredArtistIds");
  }

  @Test
  void a_null_element_is_422() {
    assertThat(fieldsRejected("{\"featuredArtistIds\":[9,null]}"))
        .containsExactly("featuredArtistIds");
  }

  @Test
  void eleven_distinct_artists_are_422() {
    assertThat(fieldsRejected("{\"featuredArtistIds\":[2,3,4,5,6,7,8,9,10,11,12]}"))
        .containsExactly("featuredArtistIds");
    verifyNoInteractions(userService);
  }

  @Test
  void the_owner_cannot_feature_on_their_own_track() {
    assertThat(fieldsRejected("{\"featuredArtistIds\":[1]}")).containsExactly("featuredArtistIds");
    verifyNoInteractions(userService);
  }

  @Test
  void an_unknown_user_is_422_and_named() {
    when(userService.resolveKnown(List.of(9L, 404L))).thenReturn(Set.of(9L));

    assertThatThrownBy(
            () -> service.updateTrack(TRACK_ID, OWNER_ID, patch("{\"featuredArtistIds\":[9,404]}")))
        .isInstanceOfSatisfying(
            InvalidInputException.class,
            e -> {
              assertThat(e.issues()).extracting(Issue::field).containsExactly("featuredArtistIds");
              assertThat(e.issues().get(0).message()).contains("404");
            });
  }

  @Test
  void every_problem_is_reported_together() {
    assertThat(fieldsRejected("{\"title\":null,\"featuredArtistIds\":[1]}"))
        .containsExactlyInAnyOrder("title", "featuredArtistIds");
  }

  @Test
  void a_rejected_patch_changes_nothing() {
    track.getFeatures().add(featureRow(9));

    fieldsRejected("{\"title\":\"valid\",\"featuredArtistIds\":[1]}");

    assertThat(track.getTitle()).isEqualTo("original");
    assertThat(track.getFeatures()).hasSize(2);
    verify(trackRepository, never()).flush();
  }

  // ---------------------------------------------------------------- helpers

  private List<String> fieldsRejected(String body) {
    PatchTrackRequest patch = patch(body);
    try {
      service.updateTrack(TRACK_ID, OWNER_ID, patch);
    } catch (InvalidInputException e) {
      return e.issues().stream().map(Issue::field).toList();
    }
    throw new AssertionError("expected the patch to be rejected: " + body);
  }

  private PatchTrackRequest patch(String body) {
    try {
      return json.readValue(body, PatchTrackRequest.class);
    } catch (Exception e) {
      throw new IllegalArgumentException(e);
    }
  }

  private TrackUserEntity featureRow(long userId) {
    return TrackUserEntity.of(track, userId, TrackRole.FEATURE);
  }

  private static TrackEntity trackOwnedBy(long ownerId) {
    TrackEntity track =
        new TrackEntity()
            .setTrackId(TRACK_ID)
            .setTitle("original")
            .setTrackStatus(TrackStatus.DRAFT);
    TrackUserEntity ownerRow = TrackUserEntity.of(track, ownerId, TrackRole.OWNER);
    track.setFeatures(new ArrayList<>(List.of(ownerRow)));
    return track;
  }

  private static TrackRole roleOf(TrackEntity track, long userId) {
    return track.getFeatures().stream()
        .filter(f -> f.userId() == userId)
        .findAny()
        .orElseThrow()
        .getRole();
  }
}
