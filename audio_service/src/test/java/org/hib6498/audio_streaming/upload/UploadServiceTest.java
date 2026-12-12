package org.hib6498.audio_streaming.upload;

import org.hib6498.audio_streaming.upload.domain.UploadState;
import org.hib6498.audio_streaming.upload.domain.UploadStatus;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.net.URL;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.hib6498.audio_streaming.exceptions.ApiException;
import org.hib6498.audio_streaming.domain.InvalidInputException;
import org.hib6498.audio_streaming.domain.Issue;
import org.hib6498.audio_streaming.exceptions.ErrorCode;
import org.hib6498.audio_streaming.exceptions.NotFoundException;
import org.hib6498.audio_streaming.store.ObjectInfo;
import org.hib6498.audio_streaming.store.ObjectStorage;
import org.hib6498.audio_streaming.store.StorageException;
import org.hib6498.audio_streaming.store.StorageKey;
import org.hib6498.audio_streaming.store.UploadTicket;
import org.hib6498.audio_streaming.track.TrackLifecycle;
import org.hib6498.audio_streaming.user.UserService;
import org.hib6498.audio_streaming.utils.NoTransactions;
import org.hib6498.audio_streaming.track.domain.IllegalTrackTransitionException;
import org.hib6498.audio_streaming.track.domain.TrackStatus;
import org.hib6498.audio_streaming.upload.domain.UploadExpiredException;
import org.hib6498.audio_streaming.upload.domain.UploadObjectMissingException;
import org.hib6498.audio_streaming.upload.events.TrackProcessEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Plain unit tests: no Spring context, no database. The repository mock hands back the same entity
 * on every call, which is what the row lock gives the real code: the second of two completions sees
 * what the first one did. Entities are never passed to assertThat: their Lombok toString() is
 * circular.
 */
@ExtendWith(MockitoExtension.class)
class UploadServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");
  private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
  private static final AudioUploadLimits LIMITS =
      new AudioUploadLimits(1_000_000L, List.of("audio/mpeg", "audio/ogg"));

  private static final long TRACK_ID = 42L;
  private static final long UPLOAD_ID = 100L;
  private static final long OWNER_ID = 7L;
  private static final long OTHER_ID = 8L;

  @Mock TrackLifecycle trackService;
  @Mock ObjectStorage objectStorage;
  @Mock StorageStatusRepository storageStatusRepository;
  @Mock TranscodeJobPublisher publisher;
  @Mock UserService userService;

  final NoTransactions tx = new NoTransactions();

  UploadService service;

  /** What the catalog would say about the track: a draft until the upload is completed. */
  AtomicReference<TrackStatus> trackStatus;

  @BeforeEach
  void setUp() {
    service =
        new UploadService(
            trackService,
            objectStorage,
            storageStatusRepository,
            publisher,
            userService,
            LIMITS,
            CLOCK,
            tx.template());

    trackStatus = new AtomicReference<>(TrackStatus.DRAFT);
    lenient().when(trackService.statusOf(TRACK_ID)).thenAnswer(call -> trackStatus.get());
    lenient()
        .doAnswer(
            call -> {
              trackStatus.set(TrackStatus.ENCODING);
              return null;
            })
        .when(trackService)
        .markEncoding(TRACK_ID);
  }

  // ---------------------------------------------------------------- starting an upload

  @Test
  void starting_creates_an_owned_draft_and_signs_the_declared_type_and_size() throws Exception {
    when(trackService.createDraft("Night Drive", OWNER_ID)).thenReturn(TRACK_ID);
    when(objectStorage.createUploadTicket(
            StorageKey.tracks("uploads/42/source"), "audio/mpeg", 800_000L, Duration.ofMinutes(20)))
        .thenReturn(ticket("http://localhost:3900/music-store/signed", "audio/mpeg"));
    when(storageStatusRepository.save(any(StorageStatusEntity.class)))
        .thenAnswer(call -> ((StorageStatusEntity) call.getArgument(0)).setId(UPLOAD_ID));

    CreateUploadResponse response =
        service.start(OWNER_ID, new CreateUploadRequest("Night Drive", "audio/mpeg", 800_000L));

    assertThat(response.uploadId()).isEqualTo(UPLOAD_ID);
    assertThat(response.trackId()).isEqualTo(TRACK_ID);
    assertThat(response.uploadUrl()).isEqualTo("http://localhost:3900/music-store/signed");
    assertThat(response.method()).isEqualTo("PUT");
    assertThat(response.headers()).isEqualTo(Map.of("Content-Type", "audio/mpeg"));
    assertThat(response.expiresAt()).isEqualTo(NOW.plusSeconds(1200));
  }

  @Test
  void starting_records_what_was_declared_so_completing_can_check_it() throws Exception {
    when(trackService.createDraft("Night Drive", OWNER_ID)).thenReturn(TRACK_ID);
    when(objectStorage.createUploadTicket(any(), any(), anyLong(), any()))
        .thenReturn(ticket("http://localhost:3900/signed", "audio/mpeg"));
    when(storageStatusRepository.save(any(StorageStatusEntity.class)))
        .thenAnswer(call -> ((StorageStatusEntity) call.getArgument(0)).setId(UPLOAD_ID));

    service.start(OWNER_ID, new CreateUploadRequest("Night Drive", "audio/mpeg", 800_000L));

    ArgumentCaptor<StorageStatusEntity> saved = ArgumentCaptor.forClass(StorageStatusEntity.class);
    verify(storageStatusRepository).save(saved.capture());
    StorageStatusEntity row = saved.getValue();
    assertThat(row.getS3Key()).isEqualTo("uploads/42/source");
    assertThat(row.getContentType()).isEqualTo("audio/mpeg");
    assertThat(row.getSizeBytes()).isEqualTo(800_000L);
    assertThat(row.getStatus()).isEqualTo(UploadStatus.PENDING);
    assertThat(row.getExpiresAt().toInstant()).isEqualTo(NOW.plusSeconds(1200));
    assertThat(row.getTrackId()).isEqualTo(TRACK_ID);
  }

  @Test
  void a_file_of_exactly_the_maximum_size_is_accepted() throws Exception {
    when(trackService.createDraft("t", OWNER_ID)).thenReturn(TRACK_ID);
    when(objectStorage.createUploadTicket(
            StorageKey.tracks("uploads/42/source"), "audio/ogg", 1_000_000L, Duration.ofMinutes(20)))
        .thenReturn(ticket("http://localhost:3900/signed", "audio/ogg"));
    when(storageStatusRepository.save(any(StorageStatusEntity.class)))
        .thenAnswer(call -> ((StorageStatusEntity) call.getArgument(0)).setId(UPLOAD_ID));

    CreateUploadResponse response =
        service.start(OWNER_ID, new CreateUploadRequest("t", "audio/ogg", 1_000_000L));

    assertThat(response.uploadId()).isEqualTo(UPLOAD_ID);
  }

  @Test
  void a_content_type_that_is_not_allowed_creates_nothing() {
    var request = new CreateUploadRequest("t", "video/mp4", 100L);

    assertThatThrownBy(() -> service.start(OWNER_ID, request))
        .isInstanceOfSatisfying(
            InvalidInputException.class,
            e ->
                assertThat(e.issues())
                    .extracting(Issue::field)
                    .containsExactly("contentType"));

    verifyNoInteractions(trackService, objectStorage);
  }

  @Test
  void a_file_over_the_limit_creates_nothing() {
    var request = new CreateUploadRequest("t", "audio/mpeg", 1_000_001L);

    assertThatThrownBy(() -> service.start(OWNER_ID, request))
        .isInstanceOfSatisfying(
            InvalidInputException.class,
            e ->
                assertThat(e.issues())
                    .extracting(Issue::field)
                    .containsExactly("sizeBytes"));

    verifyNoInteractions(trackService, objectStorage);
  }

  @Test
  void both_problems_are_reported_together() {
    var request = new CreateUploadRequest("t", "video/mp4", 5_000_000L);

    assertThatThrownBy(() -> service.start(OWNER_ID, request))
        .isInstanceOfSatisfying(
            InvalidInputException.class,
            e ->
                assertThat(e.issues())
                    .extracting(Issue::field)
                    .containsExactlyInAnyOrder("contentType", "sizeBytes"));
  }

  @Test
  void the_caller_is_made_known_before_any_transaction_is_opened() throws Exception {
    when(userService.ensureKnown(OWNER_ID))
        .thenAnswer(
            call -> {
              assertThat(tx.isOpen()).as("a transaction is open during the lookup").isFalse();
              assertThat(tx.started()).as("nothing was written before the caller is known").isZero();
              return null;
            });
    when(trackService.createDraft("Night Drive", OWNER_ID)).thenReturn(TRACK_ID);
    when(objectStorage.createUploadTicket(any(), any(), anyLong(), any()))
        .thenReturn(ticket("http://localhost:3900/signed", "audio/mpeg"));
    when(storageStatusRepository.save(any(StorageStatusEntity.class)))
        .thenAnswer(call -> ((StorageStatusEntity) call.getArgument(0)).setId(UPLOAD_ID));

    service.start(OWNER_ID, new CreateUploadRequest("Night Drive", "audio/mpeg", 800_000L));

    verify(userService).ensureKnown(OWNER_ID);
    assertThat(tx.started()).isEqualTo(1);
  }

  @Test
  void an_unknown_caller_creates_nothing() {
    doThrow(new NotFoundException(ErrorCode.USER_NOT_FOUND, "no such user"))
        .when(userService)
        .ensureKnown(OWNER_ID);

    assertThatThrownBy(
            () ->
                service.start(
                    OWNER_ID, new CreateUploadRequest("Night Drive", "audio/mpeg", 800_000L)))
        .isInstanceOf(NotFoundException.class);

    verifyNoInteractions(trackService, objectStorage, storageStatusRepository);
    assertThat(tx.started()).isZero();
  }

  @Test
  void a_request_that_breaks_the_limits_never_opens_a_transaction() {
    assertThatThrownBy(
            () ->
                service.start(
                    OWNER_ID, new CreateUploadRequest("Night Drive", "audio/mpeg", 2_000_000L)))
        .isInstanceOf(InvalidInputException.class);

    assertThat(tx.started()).isZero();
    verifyNoInteractions(trackService);
  }

  // ---------------------------------------------------------------- completing an upload

  @Test
  void the_first_completion_moves_the_track_to_encoding_and_sends_one_job() {
    StorageStatusEntity upload = pendingUpload(NOW.plusSeconds(600));
    when(storageStatusRepository.findByIdForUpdate(UPLOAD_ID)).thenReturn(Optional.of(upload));
    when(trackService.isOwner(TRACK_ID, OWNER_ID)).thenReturn(true);
    whenObjectIsInStorage(1000);

    CompleteUploadResponse response = service.complete(UPLOAD_ID, OWNER_ID);

    assertThat(response.trackId()).isEqualTo(TRACK_ID);
    assertThat(response.status()).isEqualTo(TrackStatus.ENCODING);
    assertThat(upload.getStatus()).isEqualTo(UploadStatus.COMPLETED);
    assertThat(upload.getCompletedAt().toInstant())
        .as("the time the job was queued, which the reconciler measures from")
        .isEqualTo(NOW);

    ArgumentCaptor<TrackProcessEvent> captor = ArgumentCaptor.forClass(TrackProcessEvent.class);
    verify(publisher).publish(captor.capture());
    assertThat(captor.getValue().trackId()).isEqualTo(TRACK_ID);
    assertThat(captor.getValue().s3Key()).isEqualTo("uploads/42/source");
    assertThat(captor.getValue().outputKey()).isEqualTo("tracks/42/audio.ogg");
    assertThat(captor.getValue().schemaVersion()).isEqualTo(TrackProcessEvent.SCHEMA_VERSION);
  }

  @Test
  void completing_twice_sends_exactly_one_job() {
    StorageStatusEntity upload = pendingUpload(NOW.plusSeconds(600));
    when(storageStatusRepository.findByIdForUpdate(UPLOAD_ID)).thenReturn(Optional.of(upload));
    when(trackService.isOwner(TRACK_ID, OWNER_ID)).thenReturn(true);
    whenObjectIsInStorage(1000);

    CompleteUploadResponse first = service.complete(UPLOAD_ID, OWNER_ID);
    CompleteUploadResponse second = service.complete(UPLOAD_ID, OWNER_ID);

    verify(publisher, times(1)).publish(any());
    verify(objectStorage, times(1)).stat(any());
    assertThat(first.status()).isEqualTo(TrackStatus.ENCODING);
    assertThat(second.status()).isEqualTo(TrackStatus.ENCODING);
  }

  @Test
  void completing_without_the_file_in_storage_is_409_and_changes_nothing() {
    StorageStatusEntity upload = pendingUpload(NOW.plusSeconds(600));
    when(storageStatusRepository.findByIdForUpdate(UPLOAD_ID)).thenReturn(Optional.of(upload));
    when(trackService.isOwner(TRACK_ID, OWNER_ID)).thenReturn(true);
    when(objectStorage.stat(StorageKey.tracks("uploads/42/source"))).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.complete(UPLOAD_ID, OWNER_ID))
        .isInstanceOf(UploadObjectMissingException.class);

    assertThat(upload.getStatus()).isEqualTo(UploadStatus.PENDING);
    assertThat(trackStatus.get()).isEqualTo(TrackStatus.DRAFT);
    verifyNoInteractions(publisher);
  }

  @Test
  void completing_with_a_file_of_the_wrong_size_is_409_and_changes_nothing() {
    StorageStatusEntity upload = pendingUpload(NOW.plusSeconds(600));
    when(storageStatusRepository.findByIdForUpdate(UPLOAD_ID)).thenReturn(Optional.of(upload));
    when(trackService.isOwner(TRACK_ID, OWNER_ID)).thenReturn(true);
    whenObjectIsInStorage(999);

    assertThatThrownBy(() -> service.complete(UPLOAD_ID, OWNER_ID))
        .isInstanceOf(UploadObjectMissingException.class);

    assertThat(upload.getStatus()).isEqualTo(UploadStatus.PENDING);
    verifyNoInteractions(publisher);
  }

  @Test
  void after_a_409_the_client_can_finish_the_upload_and_complete_again() {
    StorageStatusEntity upload = pendingUpload(NOW.plusSeconds(600));
    when(storageStatusRepository.findByIdForUpdate(UPLOAD_ID)).thenReturn(Optional.of(upload));
    when(trackService.isOwner(TRACK_ID, OWNER_ID)).thenReturn(true);
    when(objectStorage.stat(StorageKey.tracks("uploads/42/source")))
        .thenReturn(Optional.empty())
        .thenReturn(Optional.of(new ObjectInfo(1000, "audio/mpeg")));

    assertThatThrownBy(() -> service.complete(UPLOAD_ID, OWNER_ID))
        .isInstanceOf(UploadObjectMissingException.class);
    CompleteUploadResponse second = service.complete(UPLOAD_ID, OWNER_ID);

    assertThat(second.status()).isEqualTo(TrackStatus.ENCODING);
    verify(publisher, times(1)).publish(any());
  }

  @Test
  void when_storage_cannot_be_asked_the_failure_propagates_and_nothing_changes() {
    StorageStatusEntity upload = pendingUpload(NOW.plusSeconds(600));
    when(storageStatusRepository.findByIdForUpdate(UPLOAD_ID)).thenReturn(Optional.of(upload));
    when(trackService.isOwner(TRACK_ID, OWNER_ID)).thenReturn(true);
    when(objectStorage.stat(any())).thenThrow(new StorageException("storage down"));

    assertThatThrownBy(() -> service.complete(UPLOAD_ID, OWNER_ID))
        .isInstanceOf(StorageException.class);

    assertThat(upload.getStatus()).isEqualTo(UploadStatus.PENDING);
    verifyNoInteractions(publisher);
  }

  @Test
  void a_repeat_reports_the_current_track_status_and_sends_nothing() {
    StorageStatusEntity upload = pendingUpload(NOW.plusSeconds(600));
    upload.setStatus(UploadStatus.COMPLETED);
    trackStatus.set(TrackStatus.READY);
    when(storageStatusRepository.findByIdForUpdate(UPLOAD_ID)).thenReturn(Optional.of(upload));
    when(trackService.isOwner(TRACK_ID, OWNER_ID)).thenReturn(true);

    CompleteUploadResponse response = service.complete(UPLOAD_ID, OWNER_ID);

    assertThat(response.status()).isEqualTo(TrackStatus.READY);
    verifyNoInteractions(publisher);
  }

  @Test
  void a_repeat_is_still_accepted_after_the_upload_url_expired() {
    StorageStatusEntity upload = pendingUpload(NOW.minusSeconds(3600));
    upload.setStatus(UploadStatus.COMPLETED);
    trackStatus.set(TrackStatus.ENCODING);
    when(storageStatusRepository.findByIdForUpdate(UPLOAD_ID)).thenReturn(Optional.of(upload));
    when(trackService.isOwner(TRACK_ID, OWNER_ID)).thenReturn(true);

    CompleteUploadResponse response = service.complete(UPLOAD_ID, OWNER_ID);

    assertThat(response.status()).isEqualTo(TrackStatus.ENCODING);
    verifyNoInteractions(publisher);
  }

  @Test
  void an_upload_that_was_never_completed_and_has_expired_is_409() {
    StorageStatusEntity upload = pendingUpload(NOW.minusSeconds(1));
    when(storageStatusRepository.findByIdForUpdate(UPLOAD_ID)).thenReturn(Optional.of(upload));
    when(trackService.isOwner(TRACK_ID, OWNER_ID)).thenReturn(true);

    assertThatThrownBy(() -> service.complete(UPLOAD_ID, OWNER_ID))
        .isInstanceOf(UploadExpiredException.class);

    assertThat(upload.getStatus()).isEqualTo(UploadStatus.PENDING);
    assertThat(trackStatus.get()).isEqualTo(TrackStatus.DRAFT);
    verifyNoInteractions(publisher);
  }

  @Test
  void someone_elses_upload_is_not_found_and_nothing_changes() {
    StorageStatusEntity upload = pendingUpload(NOW.plusSeconds(600));
    when(storageStatusRepository.findByIdForUpdate(UPLOAD_ID)).thenReturn(Optional.of(upload));
    when(trackService.isOwner(TRACK_ID, OTHER_ID)).thenReturn(false);

    assertThatThrownBy(() -> service.complete(UPLOAD_ID, OTHER_ID))
        .isInstanceOfSatisfying(
            NotFoundException.class,
            e -> assertThat(e.getCode()).isEqualTo(ErrorCode.UPLOAD_NOT_FOUND));

    assertThat(upload.getStatus()).isEqualTo(UploadStatus.PENDING);
    verifyNoInteractions(publisher);
  }

  @Test
  void an_unknown_upload_is_not_found() {
    when(storageStatusRepository.findByIdForUpdate(UPLOAD_ID)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.complete(UPLOAD_ID, OWNER_ID))
        .isInstanceOfSatisfying(
            NotFoundException.class,
            e -> assertThat(e.getCode()).isEqualTo(ErrorCode.UPLOAD_NOT_FOUND));
  }

  @Test
  void a_pending_upload_whose_track_refuses_to_start_encoding_is_not_completed_and_sends_no_job() {
    StorageStatusEntity upload = pendingUpload(NOW.plusSeconds(600));
    when(storageStatusRepository.findByIdForUpdate(UPLOAD_ID)).thenReturn(Optional.of(upload));
    when(trackService.isOwner(TRACK_ID, OWNER_ID)).thenReturn(true);
    whenObjectIsInStorage(1000);
    doThrow(new IllegalTrackTransitionException(TRACK_ID, TrackStatus.ENCODING, "start encoding"))
        .when(trackService)
        .markEncoding(TRACK_ID);

    assertThatThrownBy(() -> service.complete(UPLOAD_ID, OWNER_ID))
        .isInstanceOf(IllegalTrackTransitionException.class);

    assertThat(upload.getStatus()).isEqualTo(UploadStatus.PENDING);
    verify(publisher, never()).publish(any());
  }

  // ---------------------------------------------------------------- reading an upload

  @Test
  void a_fresh_upload_is_pending_and_its_track_is_a_draft() {
    StorageStatusEntity upload = pendingUpload(NOW.plusSeconds(600));
    when(storageStatusRepository.findById(UPLOAD_ID)).thenReturn(Optional.of(upload));
    when(trackService.isOwner(TRACK_ID, OWNER_ID)).thenReturn(true);

    UploadStatusResponse response = service.get(UPLOAD_ID, OWNER_ID);

    assertThat(response.uploadId()).isEqualTo(UPLOAD_ID);
    assertThat(response.trackId()).isEqualTo(TRACK_ID);
    assertThat(response.status()).isEqualTo(UploadState.PENDING);
    assertThat(response.trackStatus()).isEqualTo(TrackStatus.DRAFT);
    assertThat(response.expiresAt()).isEqualTo(NOW.plusSeconds(600));
  }

  @Test
  void an_upload_never_completed_and_past_its_expiry_is_expired() {
    StorageStatusEntity upload = pendingUpload(NOW.minusSeconds(1));
    when(storageStatusRepository.findById(UPLOAD_ID)).thenReturn(Optional.of(upload));
    when(trackService.isOwner(TRACK_ID, OWNER_ID)).thenReturn(true);

    assertThat(service.get(UPLOAD_ID, OWNER_ID).status()).isEqualTo(UploadState.EXPIRED);
  }

  @Test
  void a_completed_upload_is_completed_even_after_its_expiry() {
    StorageStatusEntity upload = pendingUpload(NOW.minusSeconds(3600));
    upload.setStatus(UploadStatus.COMPLETED);
    trackStatus.set(TrackStatus.READY);
    when(storageStatusRepository.findById(UPLOAD_ID)).thenReturn(Optional.of(upload));
    when(trackService.isOwner(TRACK_ID, OWNER_ID)).thenReturn(true);

    UploadStatusResponse response = service.get(UPLOAD_ID, OWNER_ID);

    assertThat(response.status()).isEqualTo(UploadState.COMPLETED);
    assertThat(response.trackStatus()).isEqualTo(TrackStatus.READY);
  }

  @Test
  void reading_someone_elses_upload_is_not_found() {
    StorageStatusEntity upload = pendingUpload(NOW.plusSeconds(600));
    when(storageStatusRepository.findById(UPLOAD_ID)).thenReturn(Optional.of(upload));
    when(trackService.isOwner(TRACK_ID, OTHER_ID)).thenReturn(false);

    assertThatThrownBy(() -> service.get(UPLOAD_ID, OTHER_ID))
        .isInstanceOfSatisfying(
            NotFoundException.class,
            e -> assertThat(e.getCode()).isEqualTo(ErrorCode.UPLOAD_NOT_FOUND));
  }

  // ---------------------------------------------------------------- helpers

  private void whenObjectIsInStorage(long sizeBytes) {
    when(objectStorage.stat(StorageKey.tracks("uploads/42/source")))
        .thenReturn(Optional.of(new ObjectInfo(sizeBytes, "audio/mpeg")));
  }

  private static UploadTicket ticket(String url, String contentType) throws Exception {
    return new UploadTicket(
        new URL(url), Map.of("Content-Type", contentType), NOW.plusSeconds(1200));
  }

  private static StorageStatusEntity pendingUpload(Instant expiresAt) {
    return new StorageStatusEntity()
        .setId(UPLOAD_ID)
        .setS3Key("uploads/42/source")
        .setStatus(UploadStatus.PENDING)
        .setContentType("audio/mpeg")
        .setSizeBytes(1000L)
        .setExpiresAt(java.sql.Timestamp.from(expiresAt))
        .setTrackId(TRACK_ID);
  }
}
