package org.hib6498.audio_streaming.track;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.hib6498.audio_streaming.exceptions.ApiExceptionHandler.FieldIssue;
import org.hib6498.audio_streaming.exceptions.ValidationFailedException;
import org.hib6498.audio_streaming.playlist.PlaylistService;
import org.hib6498.audio_streaming.store.S3StorageService;
import org.hib6498.audio_streaming.store.StorageService;
import org.hib6498.audio_streaming.track.dtos.PatchTrackRequest;
import org.hib6498.audio_streaming.user.UserInfoEntity;
import org.hib6498.audio_streaming.user.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * The rules of PATCH /tracks/{id} for its owner. The patches are built from JSON, as the controller
 * receives them, because "absent" and "null" only differ there. Entities are never passed to
 * assertThat: their Lombok toString() is circular.
 */
@ExtendWith(MockitoExtension.class)
class TrackServiceUpdateTest {

  private static final long TRACK_ID = 10L;
  private static final long OWNER_ID = 1L;

  private final ObjectMapper json = new ObjectMapper();

  @Mock TrackRepository trackRepository;
  @Mock StorageService storageService;
  @Mock UserService userService;
  @Mock S3StorageService s3StorageService;
  @Mock PlaylistService playlistService;

  TrackService service;
  TrackEntity track;

  @BeforeEach
  void setUp() {
    service =
        new TrackService(
            trackRepository, storageService, userService, s3StorageService, playlistService);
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
    when(userService.gatherUsersInfo(List.of(9L, 12L))).thenReturn(List.of(user(9), user(12)));

    service.updateTrack(TRACK_ID, OWNER_ID, patch("{\"featuredArtistIds\":[9,12]}"));

    assertThat(track.getTitle()).isEqualTo("original");
    assertThat(roleOf(track, OWNER_ID)).isEqualTo(TrackRole.OWNER);
    assertThat(roleOf(track, 9L)).isEqualTo(TrackRole.FEATURE);
    assertThat(roleOf(track, 12L)).isEqualTo(TrackRole.FEATURE);
    assertThat(track.getFeatures()).hasSize(3);
  }

  @Test
  void an_empty_list_removes_every_featured_artist_and_the_owner_stays() {
    track.getFeatures().add(featureRow(user(9)));

    service.updateTrack(TRACK_ID, OWNER_ID, patch("{\"featuredArtistIds\":[]}"));

    assertThat(track.getFeatures()).hasSize(1);
    assertThat(roleOf(track, OWNER_ID)).isEqualTo(TrackRole.OWNER);
    verifyNoInteractions(userService);
  }

  @Test
  void both_fields_can_change_in_one_patch() {
    when(userService.gatherUsersInfo(List.of(9L))).thenReturn(List.of(user(9)));

    service.updateTrack(TRACK_ID, OWNER_ID, patch("{\"title\":\"T\",\"featuredArtistIds\":[9]}"));

    assertThat(track.getTitle()).isEqualTo("T");
    assertThat(track.getFeatures()).hasSize(2);
  }

  @Test
  void the_same_id_twice_counts_once() {
    when(userService.gatherUsersInfo(List.of(9L))).thenReturn(List.of(user(9)));

    service.updateTrack(TRACK_ID, OWNER_ID, patch("{\"featuredArtistIds\":[9,9]}"));

    assertThat(track.getFeatures()).hasSize(2);
  }

  @Test
  void ten_artists_are_allowed() {
    List<Long> ids = List.of(2L, 3L, 4L, 5L, 6L, 7L, 8L, 9L, 10L, 11L);
    when(userService.gatherUsersInfo(ids)).thenReturn(ids.stream().map(id -> user(id)).toList());

    service.updateTrack(
        TRACK_ID, OWNER_ID, patch("{\"featuredArtistIds\":[2,3,4,5,6,7,8,9,10,11]}"));

    assertThat(track.getFeatures()).hasSize(11);
  }

  @Test
  void a_title_of_exactly_255_characters_is_allowed() {
    service.updateTrack(TRACK_ID, OWNER_ID, patch("{\"title\":\"" + "x".repeat(255) + "\"}"));

    assertThat(track.getTitle()).hasSize(255);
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
    when(userService.gatherUsersInfo(List.of(9L, 404L))).thenReturn(List.of(user(9)));

    assertThatThrownBy(
            () -> service.updateTrack(TRACK_ID, OWNER_ID, patch("{\"featuredArtistIds\":[9,404]}")))
        .isInstanceOfSatisfying(
            ValidationFailedException.class,
            e -> {
              assertThat(e.getErrors())
                  .extracting(FieldIssue::field)
                  .containsExactly("featuredArtistIds");
              assertThat(e.getErrors().get(0).message()).contains("404");
            });
  }

  @Test
  void every_problem_is_reported_together() {
    assertThat(fieldsRejected("{\"title\":null,\"featuredArtistIds\":[1]}"))
        .containsExactlyInAnyOrder("title", "featuredArtistIds");
  }

  @Test
  void a_rejected_patch_changes_nothing() {
    track.getFeatures().add(featureRow(user(9)));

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
    } catch (ValidationFailedException e) {
      return e.getErrors().stream().map(FieldIssue::field).toList();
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

  private static UserInfoEntity user(long id) {
    return new UserInfoEntity().setUserId(id).setUsername("user" + id).setDisplayName("User " + id);
  }

  private TrackUserEntity featureRow(UserInfoEntity user) {
    return new TrackUserEntity()
        .setKey(new TrackUserKey().setTrackId(TRACK_ID).setUserId(user.getUserId()))
        .setTrack(track)
        .setUserInfo(user)
        .setRole(TrackRole.FEATURE);
  }

  private static TrackEntity trackOwnedBy(long ownerId) {
    TrackEntity track =
        new TrackEntity()
            .setTrackId(TRACK_ID)
            .setTitle("original")
            .setTrackStatus(TrackStatus.DRAFT);
    TrackUserEntity ownerRow =
        new TrackUserEntity()
            .setKey(new TrackUserKey().setTrackId(TRACK_ID).setUserId(ownerId))
            .setTrack(track)
            .setUserInfo(user(ownerId))
            .setRole(TrackRole.OWNER);
    track.setFeatures(new ArrayList<>(List.of(ownerRow)));
    return track;
  }

  private static TrackRole roleOf(TrackEntity track, long userId) {
    return track.getFeatures().stream()
        .filter(f -> f.getUserInfo().getUserId() == userId)
        .findAny()
        .orElseThrow()
        .getRole();
  }
}
