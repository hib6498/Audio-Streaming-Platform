package org.hib6498.audio_streaming.playlist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.hib6498.audio_streaming.cache.ResponseCache;
import org.hib6498.audio_streaming.domain.InvalidInputException;
import org.hib6498.audio_streaming.domain.Issue;
import org.hib6498.audio_streaming.exceptions.ApiException;
import org.hib6498.audio_streaming.exceptions.ErrorCode;
import org.hib6498.audio_streaming.exceptions.NotFoundException;
import org.hib6498.audio_streaming.playlist.domain.NotPlaylistOwnerException;
import org.hib6498.audio_streaming.playlist.dtos.CreatePlaylistRequest;
import org.hib6498.audio_streaming.playlist.dtos.PatchPlaylistRequest;
import org.hib6498.audio_streaming.playlist.dtos.PlaylistResponse;
import org.hib6498.audio_streaming.track.TrackQueryService;
import org.hib6498.audio_streaming.track.domain.TrackNotReadyException;
import org.hib6498.audio_streaming.track.domain.TrackNotVisibleException;
import org.hib6498.audio_streaming.user.UserService;
import org.hib6498.audio_streaming.utils.NoTransactions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

/**
 * The rules of changing a playlist: ownership is checked before anything else, in the order the
 * contract states, and every validation problem is reported at once. Plain unit tests; entities are
 * never passed to assertThat because their Lombok toString() is circular.
 */
@ExtendWith(MockitoExtension.class)
class PlaylistServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-01T10:15:30Z");
  private static final long PLAYLIST_ID = 5L;
  private static final long TRACK_ID = 10L;
  private static final long OWNER_ID = 7L;
  private static final long OTHER_ID = 8L;

  @Mock PlaylistRepository playlistRepository;
  @Mock PlaylistTrackRepository playlistTrackRepository;
  @Mock PlaylistQueryService playlistQueryService;
  @Mock TrackQueryService trackQueryService;
  @Mock UserService userService;

  final NoTransactions tx = new NoTransactions();
  PlaylistService service;

  @BeforeEach
  void setUp() {
    service =
        new PlaylistService(
            playlistRepository,
            playlistTrackRepository,
            playlistQueryService,
            trackQueryService,
            userService,
            Clock.fixed(NOW, ZoneOffset.UTC),
            tx.template(), mock(ResponseCache.class),
            mock(ApplicationEventPublisher.class));
  }

  private PlaylistEntity ownedPlaylist() {
    PlaylistEntity playlist =
        new PlaylistEntity()
            .setPlaylistId(PLAYLIST_ID)
            .setTitle("Road trip")
            .setDescription("Long drives")
            .setOwnerId(OWNER_ID);
    when(playlistQueryService.find(PLAYLIST_ID)).thenReturn(playlist);
    return playlist;
  }

  private static NotFoundException playlistNotFound() {
    return new NotFoundException(ErrorCode.PLAYLIST_NOT_FOUND, "The playlist was not found.");
  }

  private static ErrorCode codeOf(Throwable thrown) {
    return ((ApiException) thrown).getCode();
  }

  // ---------------------------------------------------------------- create

  @Test
  void creating_trims_the_title_and_makes_the_caller_the_owner() {
    Long owner = OWNER_ID;
    when(playlistRepository.saveAndFlush(any())).thenAnswer(call -> call.getArgument(0));

    service.create(owner, new CreatePlaylistRequest("  Road trip \n", "Long drives"));

    ArgumentCaptor<PlaylistEntity> saved = ArgumentCaptor.forClass(PlaylistEntity.class);
    verify(playlistRepository).saveAndFlush(saved.capture());
    assertThat(saved.getValue().getTitle()).isEqualTo("Road trip");
    assertThat(saved.getValue().getDescription()).isEqualTo("Long drives");
    assertThat(saved.getValue().getOwnerId()).isEqualTo(OWNER_ID);
  }

  @Test
  void a_missing_or_blank_description_is_stored_as_no_description() {
    Long owner = OWNER_ID;
    when(playlistRepository.saveAndFlush(any())).thenAnswer(call -> call.getArgument(0));

    service.create(owner, new CreatePlaylistRequest("A", null));
    service.create(owner, new CreatePlaylistRequest("B", "   "));

    ArgumentCaptor<PlaylistEntity> saved = ArgumentCaptor.forClass(PlaylistEntity.class);
    verify(playlistRepository, times(2)).saveAndFlush(saved.capture());
    assertThat(saved.getAllValues()).extracting(PlaylistEntity::getDescription).containsOnlyNulls();
  }

  @Test
  void the_limits_are_inclusive_255_characters_is_fine() {
    Long owner = OWNER_ID;
    when(playlistRepository.saveAndFlush(any())).thenAnswer(call -> call.getArgument(0));

    service.create(owner, new CreatePlaylistRequest("t".repeat(255), "d".repeat(255)));

    verify(playlistRepository).saveAndFlush(any());
  }

  @Test
  void an_invalid_playlist_reports_every_problem_at_once_and_saves_nothing() {
    Long owner = OWNER_ID;

    assertThatThrownBy(
            () -> service.create(owner, new CreatePlaylistRequest("   ", "d".repeat(256))))
        .isInstanceOfSatisfying(
            InvalidInputException.class,
            e ->
                assertThat(e.issues())
                    .extracting(Issue::field)
                    .containsExactly("title", "description"));

    verifyNoInteractions(playlistRepository);
  }

  @Test
  void a_missing_or_too_long_title_is_rejected() {
    Long owner = OWNER_ID;

    assertThatThrownBy(() -> service.create(owner, new CreatePlaylistRequest(null, null)))
        .isInstanceOf(InvalidInputException.class);
    assertThatThrownBy(
            () -> service.create(owner, new CreatePlaylistRequest("t".repeat(256), null)))
        .isInstanceOf(InvalidInputException.class);

    verifyNoInteractions(playlistRepository);
  }

  @Test
  void creating_answers_with_the_stored_playlist() {
    PlaylistResponse answer = org.mockito.Mockito.mock(PlaylistResponse.class);
    when(playlistRepository.saveAndFlush(any()))
        .thenAnswer(call -> ((PlaylistEntity) call.getArgument(0)).setPlaylistId(55L));
    when(playlistQueryService.toResponse(any(PlaylistEntity.class))).thenReturn(answer);

    PlaylistResponse response =
        service.create(OWNER_ID, new CreatePlaylistRequest("Road trip", null));

    assertThat(response).isSameAs(answer);
    ArgumentCaptor<PlaylistEntity> built = ArgumentCaptor.forClass(PlaylistEntity.class);
    verify(playlistQueryService).toResponse(built.capture());
    assertThat(built.getValue().getPlaylistId()).isEqualTo(55L);
  }

  @Test
  void the_caller_is_made_known_before_a_transaction_is_opened() {
    when(userService.ensureKnown(OWNER_ID))
        .thenAnswer(call -> {
          assertThat(tx.isOpen()).as("a transaction is open during the lookup").isFalse();
          assertThat(tx.started()).isZero();
          return null;
        });
    when(playlistRepository.saveAndFlush(any())).thenAnswer(call -> call.getArgument(0));

    service.create(OWNER_ID, new CreatePlaylistRequest("Road trip", null));

    verify(userService).ensureKnown(OWNER_ID);
    assertThat(tx.started()).isEqualTo(1);
  }

  @Test
  void an_unknown_caller_creates_nothing() {
    doThrow(new NotFoundException(ErrorCode.USER_NOT_FOUND, "no such user"))
        .when(userService)
        .ensureKnown(OWNER_ID);

    assertThatThrownBy(() -> service.create(OWNER_ID, new CreatePlaylistRequest("Road trip", null)))
        .isInstanceOf(NotFoundException.class);

    verifyNoInteractions(playlistRepository);
    assertThat(tx.started()).isZero();
  }

  // ---------------------------------------------------------------- update

  @Test
  void a_field_that_is_absent_from_the_patch_is_left_alone() {
    PlaylistEntity playlist = ownedPlaylist();
    PatchPlaylistRequest patch = new PatchPlaylistRequest();
    patch.setTitle("  Night drive ");

    service.update(PLAYLIST_ID, OWNER_ID, patch);

    assertThat(playlist.getTitle()).isEqualTo("Night drive");
    assertThat(playlist.getDescription()).isEqualTo("Long drives");
  }

  @Test
  void updating_answers_with_the_playlist_as_it_now_is() {
    PlaylistEntity playlist = ownedPlaylist();
    PlaylistResponse answer = org.mockito.Mockito.mock(PlaylistResponse.class);
    when(playlistQueryService.toResponse(playlist)).thenReturn(answer);
    PatchPlaylistRequest patch = new PatchPlaylistRequest();
    patch.setTitle("Night drive");

    assertThat(service.update(PLAYLIST_ID, OWNER_ID, patch)).isSameAs(answer);
  }

  @Test
  void a_description_that_is_null_in_the_patch_clears_it() {
    PlaylistEntity playlist = ownedPlaylist();
    PatchPlaylistRequest patch = new PatchPlaylistRequest();
    patch.setDescription(null);

    service.update(PLAYLIST_ID, OWNER_ID, patch);

    assertThat(playlist.getDescription()).isNull();
    assertThat(playlist.getTitle()).isEqualTo("Road trip");
  }

  @Test
  void a_title_that_is_null_in_the_patch_is_rejected_and_nothing_changes() {
    PlaylistEntity playlist = ownedPlaylist();
    PatchPlaylistRequest patch = new PatchPlaylistRequest();
    patch.setTitle(null);
    patch.setDescription("changed");

    assertThatThrownBy(() -> service.update(PLAYLIST_ID, OWNER_ID, patch))
        .isInstanceOfSatisfying(
            InvalidInputException.class,
            e -> assertThat(e.issues()).extracting(Issue::field).containsExactly("title"));

    assertThat(playlist.getTitle()).isEqualTo("Road trip");
    assertThat(playlist.getDescription()).isEqualTo("Long drives");
  }

  @Test
  void an_empty_patch_is_rejected() {
    ownedPlaylist();

    assertThatThrownBy(() -> service.update(PLAYLIST_ID, OWNER_ID, new PatchPlaylistRequest()))
        .isInstanceOfSatisfying(
            InvalidInputException.class,
            e -> assertThat(e.issues()).extracting(Issue::field).containsExactly("body"));
  }

  @Test
  void updating_a_playlist_that_is_not_yours_is_403_even_with_an_invalid_patch() {
    ownedPlaylist();

    assertThatThrownBy(() -> service.update(PLAYLIST_ID, OTHER_ID, new PatchPlaylistRequest()))
        .isInstanceOf(NotPlaylistOwnerException.class)
        .hasMessage("You do not own this playlist");
  }

  @Test
  void updating_a_missing_playlist_is_404_playlist_not_found() {
    when(playlistQueryService.find(PLAYLIST_ID)).thenThrow(playlistNotFound());

    assertThatThrownBy(() -> service.update(PLAYLIST_ID, OWNER_ID, new PatchPlaylistRequest()))
        .satisfies(e -> assertThat(codeOf(e)).isEqualTo(ErrorCode.PLAYLIST_NOT_FOUND));
  }

  // ---------------------------------------------------------------- delete

  @Test
  void deleting_removes_the_entries_first_and_never_touches_the_tracks() {
    PlaylistEntity playlist = ownedPlaylist();

    service.delete(PLAYLIST_ID, OWNER_ID);

    InOrder order = inOrder(playlistTrackRepository, playlistRepository);
    order.verify(playlistTrackRepository).deleteAllOfPlaylist(PLAYLIST_ID);
    order.verify(playlistRepository).delete(playlist);
    verifyNoInteractions(trackQueryService);
  }

  @Test
  void deleting_a_playlist_that_is_not_yours_is_403_and_deletes_nothing() {
    ownedPlaylist();

    assertThatThrownBy(() -> service.delete(PLAYLIST_ID, OTHER_ID))
        .isInstanceOf(NotPlaylistOwnerException.class);

    verifyNoInteractions(playlistTrackRepository);
    verify(playlistRepository, never()).delete(any());
  }

  @Test
  void deleting_a_missing_playlist_is_404() {
    when(playlistQueryService.find(PLAYLIST_ID)).thenThrow(playlistNotFound());

    assertThatThrownBy(() -> service.delete(PLAYLIST_ID, OWNER_ID))
        .satisfies(e -> assertThat(codeOf(e)).isEqualTo(ErrorCode.PLAYLIST_NOT_FOUND));
  }

  // ---------------------------------------------------------------- add a track

  @Test
  void adding_a_ready_track_records_when_it_was_added() {
    ownedPlaylist();
    service.addTrack(PLAYLIST_ID, TRACK_ID, OWNER_ID);

    verify(trackQueryService).requireReadyFor(TRACK_ID, OWNER_ID);
    verify(playlistTrackRepository).addIfAbsent(PLAYLIST_ID, TRACK_ID, Timestamp.from(NOW));
  }

  @Test
  void adding_to_a_playlist_that_is_not_yours_is_403_before_the_track_is_even_looked_up() {
    ownedPlaylist();

    assertThatThrownBy(() -> service.addTrack(PLAYLIST_ID, TRACK_ID, OTHER_ID))
        .isInstanceOf(NotPlaylistOwnerException.class);

    verifyNoInteractions(trackQueryService, playlistTrackRepository);
  }

  @Test
  void adding_to_a_missing_playlist_is_404_playlist_not_found() {
    when(playlistQueryService.find(PLAYLIST_ID)).thenThrow(playlistNotFound());

    assertThatThrownBy(() -> service.addTrack(PLAYLIST_ID, TRACK_ID, OWNER_ID))
        .satisfies(e -> assertThat(codeOf(e)).isEqualTo(ErrorCode.PLAYLIST_NOT_FOUND));

    verifyNoInteractions(trackQueryService, playlistTrackRepository);
  }

  @Test
  void a_track_the_caller_may_not_see_is_404_track_not_found() {
    ownedPlaylist();
    doThrow(new TrackNotVisibleException())
        .when(trackQueryService)
        .requireReadyFor(TRACK_ID, OWNER_ID);

    assertThatThrownBy(() -> service.addTrack(PLAYLIST_ID, TRACK_ID, OWNER_ID))
        .isInstanceOf(TrackNotVisibleException.class);

    verifyNoInteractions(playlistTrackRepository);
  }

  @Test
  void the_callers_own_track_that_is_not_ready_is_409_track_not_ready() {
    ownedPlaylist();
    doThrow(new TrackNotReadyException())
        .when(trackQueryService)
        .requireReadyFor(TRACK_ID, OWNER_ID);

    assertThatThrownBy(() -> service.addTrack(PLAYLIST_ID, TRACK_ID, OWNER_ID))
        .isInstanceOf(TrackNotReadyException.class);

    verifyNoInteractions(playlistTrackRepository);
  }

  // ---------------------------------------------------------------- remove a track

  @Test
  void removing_deletes_the_entry_without_looking_the_track_up() {
    ownedPlaylist();

    service.removeTrack(PLAYLIST_ID, TRACK_ID, OWNER_ID);

    verify(playlistTrackRepository).deleteEntry(PLAYLIST_ID, TRACK_ID);
    verifyNoInteractions(trackQueryService);
  }

  @Test
  void removing_from_a_playlist_that_is_not_yours_is_403() {
    ownedPlaylist();

    assertThatThrownBy(() -> service.removeTrack(PLAYLIST_ID, TRACK_ID, OTHER_ID))
        .isInstanceOf(NotPlaylistOwnerException.class);

    verifyNoInteractions(playlistTrackRepository);
  }

  @Test
  void removing_from_a_missing_playlist_is_404() {
    when(playlistQueryService.find(PLAYLIST_ID)).thenThrow(playlistNotFound());

    assertThatThrownBy(() -> service.removeTrack(PLAYLIST_ID, TRACK_ID, OWNER_ID))
        .satisfies(e -> assertThat(codeOf(e)).isEqualTo(ErrorCode.PLAYLIST_NOT_FOUND));
  }
}
