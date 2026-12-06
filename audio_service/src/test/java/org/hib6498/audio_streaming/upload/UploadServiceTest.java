package org.hib6498.audio_streaming.upload;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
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
import org.hib6498.audio_streaming.exceptions.ApiException;
import org.hib6498.audio_streaming.exceptions.ApiExceptionHandler.FieldIssue;
import org.hib6498.audio_streaming.exceptions.ErrorCode;
import org.hib6498.audio_streaming.exceptions.NotFoundException;
import org.hib6498.audio_streaming.exceptions.ValidationFailedException;
import org.hib6498.audio_streaming.store.ObjectInfo;
import org.hib6498.audio_streaming.store.ObjectStorage;
import org.hib6498.audio_streaming.store.StorageException;
import org.hib6498.audio_streaming.store.StorageKey;
import org.hib6498.audio_streaming.store.StorageStatusEntity;
import org.hib6498.audio_streaming.store.StorageStatusRepository;
import org.hib6498.audio_streaming.store.UploadStatus;
import org.hib6498.audio_streaming.store.UploadTicket;
import org.hib6498.audio_streaming.track.TrackEntity;
import org.hib6498.audio_streaming.track.TrackEventProducer;
import org.hib6498.audio_streaming.track.TrackService;
import org.hib6498.audio_streaming.track.TrackStatus;
import org.hib6498.audio_streaming.track.TrackUserService;
import org.hib6498.audio_streaming.track.dtos.TrackProcessEvent;
import org.hib6498.audio_streaming.user.UserInfoEntity;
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

  @Mock TrackService trackService;
  @Mock TrackUserService trackUserService;
  @Mock ObjectStorage objectStorage;
  @Mock StorageStatusRepository storageStatusRepository;
  @Mock TrackEventProducer trackEventProducer;

  UploadService service;

  @BeforeEach
  void setUp() {
    service =
        new UploadService(
            trackService,
            trackUserService,
            objectStorage,
            storageStatusRepository,
            trackEventProducer,
            LIMITS,
            CLOCK);
  }

  // ---------------------------------------------------------------- starting an upload

  @Test
  void starting_creates_an_owned_draft_and_signs_the_declared_type_and_size() throws Exception {
    UserInfoEntity owner = user(OWNER_ID);
    TrackEntity track = new TrackEntity().setTrackId(TRACK_ID).setTitle("Night Drive");
    when(trackService.initializeTrackInfo("Night Drive")).thenReturn(track);
    when(objectStorage.createUploadTicket(
            StorageKey.tracks("uploads/42/source"), "audio/mpeg", 800_000L, Duration.ofMinutes(20)))
        .thenReturn(ticket("http://localhost:3900/music-store/signed", "audio/mpeg"));
    when(storageStatusRepository.save(any(StorageStatusEntity.class)))
        .thenAnswer(call -> ((StorageStatusEntity) call.getArgument(0)).setId(UPLOAD_ID));

    CreateUploadResponse response =
        service.start(owner, new CreateUploadRequest("Night Drive", "audio/mpeg", 800_000L));

    verify(trackUserService).saveFeaturesForTrack(track, List.of(owner), OWNER_ID);
    assertThat(response.uploadId()).isEqualTo(UPLOAD_ID);
    assertThat(response.trackId()).isEqualTo(TRACK_ID);
    assertThat(response.uploadUrl()).isEqualTo("http://localhost:3900/music-store/signed");
    assertThat(response.method()).isEqualTo("PUT");
    assertThat(response.headers()).isEqualTo(Map.of("Content-Type", "audio/mpeg"));
    assertThat(response.expiresAt()).isEqualTo(NOW.plusSeconds(1200));
  }

  @Test
  void starting_records_what_was_declared_so_completing_can_check_it() throws Exception {
    TrackEntity track = new TrackEntity().setTrackId(TRACK_ID).setTitle("Night Drive");
    when(trackService.initializeTrackInfo("Night Drive")).thenReturn(track);
    when(objectStorage.createUploadTicket(any(), any(), anyLong(), any()))
        .thenReturn(ticket("http://localhost:3900/signed", "audio/mpeg"));
    when(storageStatusRepository.save(any(StorageStatusEntity.class)))
        .thenAnswer(call -> ((StorageStatusEntity) call.getArgument(0)).setId(UPLOAD_ID));

    service.start(user(OWNER_ID), new CreateUploadRequest("Night Drive", "audio/mpeg", 800_000L));

    ArgumentCaptor<StorageStatusEntity> saved = ArgumentCaptor.forClass(StorageStatusEntity.class);
    verify(storageStatusRepository).save(saved.capture());
    StorageStatusEntity row = saved.getValue();
    assertThat(row.getS3Key()).isEqualTo("uploads/42/source");
    assertThat(row.getContentType()).isEqualTo("audio/mpeg");
    assertThat(row.getSizeBytes()).isEqualTo(800_000L);
    assertThat(row.getStatus()).isEqualTo(UploadStatus.PENDING);
    assertThat(row.getExpiresAt().toInstant()).isEqualTo(NOW.plusSeconds(1200));
    assertThat(track.getStore()).isSameAs(row);
  }

  @Test
  void a_file_of_exactly_the_maximum_size_is_accepted() throws Exception {
    TrackEntity track = new TrackEntity().setTrackId(TRACK_ID);
    when(trackService.initializeTrackInfo("t")).thenReturn(track);
    when(objectStorage.createUploadTicket(
            StorageKey.tracks("uploads/42/source"), "audio/ogg", 1_000_000L, Duration.ofMinutes(20)))
        .thenReturn(ticket("http://localhost:3900/signed", "audio/ogg"));
    when(storageStatusRepository.save(any(StorageStatusEntity.class)))
        .thenAnswer(call -> ((StorageStatusEntity) call.getArgument(0)).setId(UPLOAD_ID));

    CreateUploadResponse response =
        service.start(user(OWNER_ID), new CreateUploadRequest("t", "audio/ogg", 1_000_000L));

    assertThat(response.uploadId()).isEqualTo(UPLOAD_ID);
  }

  @Test
  void a_content_type_that_is_not_allowed_creates_nothing() {
    var request = new CreateUploadRequest("t", "video/mp4", 100L);

    assertThatThrownBy(() -> service.start(user(OWNER_ID), request))
        .isInstanceOfSatisfying(
            ValidationFailedException.class,
            e ->
                assertThat(e.getErrors())
                    .extracting(FieldIssue::field)
                    .containsExactly("contentType"));

    verifyNoInteractions(trackService, trackUserService, objectStorage);
  }

  @Test
  void a_file_over_the_limit_creates_nothing() {
    var request = new CreateUploadRequest("t", "audio/mpeg", 1_000_001L);

    assertThatThrownBy(() -> service.start(user(OWNER_ID), request))
        .isInstanceOfSatisfying(
            ValidationFailedException.class,
            e ->
                assertThat(e.getErrors())
                    .extracting(FieldIssue::field)
                    .containsExactly("sizeBytes"));

    verifyNoInteractions(trackService, trackUserService, objectStorage);
  }

  @Test
  void both_problems_are_reported_together() {
    var request = new CreateUploadRequest("t", "video/mp4", 5_000_000L);

    assertThatThrownBy(() -> service.start(user(OWNER_ID), request))
        .isInstanceOfSatisfying(
            ValidationFailedException.class,
            e ->
                assertThat(e.getErrors())
                    .extracting(FieldIssue::field)
                    .containsExactlyInAnyOrder("contentType", "sizeBytes"));
  }

  // ---------------------------------------------------------------- completing an upload

  @Test
  void the_first_completion_moves_the_track_to_encoding_and_sends_one_job() {
    StorageStatusEntity upload = pendingUpload(NOW.plusSeconds(600));
    when(storageStatusRepository.findByIdForUpdate(UPLOAD_ID)).thenReturn(Optional.of(upload));
    when(trackUserService.isOwner(TRACK_ID, OWNER_ID)).thenReturn(true);
    whenObjectIsInStorage(1000);

    CompleteUploadResponse response = service.complete(UPLOAD_ID, OWNER_ID);

    assertThat(response.trackId()).isEqualTo(TRACK_ID);
    assertThat(response.status()).isEqualTo(TrackStatus.ENCODING);
    assertThat(upload.getStatus()).isEqualTo(UploadStatus.COMPLETED);

    ArgumentCaptor<TrackProcessEvent> captor = ArgumentCaptor.forClass(TrackProcessEvent.class);
    verify(trackEventProducer).sendTrackProcessEvent(captor.capture());
    assertThat(captor.getValue().trackId()).isEqualTo(TRACK_ID);
    assertThat(captor.getValue().s3Key()).isEqualTo("uploads/42/source");
    assertThat(captor.getValue().outputKey()).isEqualTo("tracks/42/audio.ogg");
  }

  @Test
  void completing_twice_sends_exactly_one_job() {
    StorageStatusEntity upload = pendingUpload(NOW.plusSeconds(600));
    when(storageStatusRepository.findByIdForUpdate(UPLOAD_ID)).thenReturn(Optional.of(upload));
    when(trackUserService.isOwner(TRACK_ID, OWNER_ID)).thenReturn(true);
    whenObjectIsInStorage(1000);

    CompleteUploadResponse first = service.complete(UPLOAD_ID, OWNER_ID);
    CompleteUploadResponse second = service.complete(UPLOAD_ID, OWNER_ID);

    verify(trackEventProducer, times(1)).sendTrackProcessEvent(any());
    verify(objectStorage, times(1)).stat(any());
    assertThat(first.status()).isEqualTo(TrackStatus.ENCODING);
    assertThat(second.status()).isEqualTo(TrackStatus.ENCODING);
  }

  @Test
  void completing_without_the_file_in_storage_is_409_and_changes_nothing() {
    StorageStatusEntity upload = pendingUpload(NOW.plusSeconds(600));
    when(storageStatusRepository.findByIdForUpdate(UPLOAD_ID)).thenReturn(Optional.of(upload));
    when(trackUserService.isOwner(TRACK_ID, OWNER_ID)).thenReturn(true);
    when(objectStorage.stat(StorageKey.tracks("uploads/42/source"))).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.complete(UPLOAD_ID, OWNER_ID))
        .isInstanceOfSatisfying(
            ApiException.class,
            e -> assertThat(e.getCode()).isEqualTo(ErrorCode.UPLOAD_OBJECT_MISSING));

    assertThat(upload.getStatus()).isEqualTo(UploadStatus.PENDING);
    assertThat(upload.getTrack().getTrackStatus()).isEqualTo(TrackStatus.DRAFT);
    verifyNoInteractions(trackEventProducer);
  }

  @Test
  void completing_with_a_file_of_the_wrong_size_is_409_and_changes_nothing() {
    StorageStatusEntity upload = pendingUpload(NOW.plusSeconds(600));
    when(storageStatusRepository.findByIdForUpdate(UPLOAD_ID)).thenReturn(Optional.of(upload));
    when(trackUserService.isOwner(TRACK_ID, OWNER_ID)).thenReturn(true);
    whenObjectIsInStorage(999);

    assertThatThrownBy(() -> service.complete(UPLOAD_ID, OWNER_ID))
        .isInstanceOfSatisfying(
            ApiException.class,
            e -> assertThat(e.getCode()).isEqualTo(ErrorCode.UPLOAD_OBJECT_MISSING));

    assertThat(upload.getStatus()).isEqualTo(UploadStatus.PENDING);
    verifyNoInteractions(trackEventProducer);
  }

  @Test
  void after_a_409_the_client_can_finish_the_upload_and_complete_again() {
    StorageStatusEntity upload = pendingUpload(NOW.plusSeconds(600));
    when(storageStatusRepository.findByIdForUpdate(UPLOAD_ID)).thenReturn(Optional.of(upload));
    when(trackUserService.isOwner(TRACK_ID, OWNER_ID)).thenReturn(true);
    when(objectStorage.stat(StorageKey.tracks("uploads/42/source")))
        .thenReturn(Optional.empty())
        .thenReturn(Optional.of(new ObjectInfo(1000, "audio/mpeg")));

    assertThatThrownBy(() -> service.complete(UPLOAD_ID, OWNER_ID)).isInstanceOf(ApiException.class);
    CompleteUploadResponse second = service.complete(UPLOAD_ID, OWNER_ID);

    assertThat(second.status()).isEqualTo(TrackStatus.ENCODING);
    verify(trackEventProducer, times(1)).sendTrackProcessEvent(any());
  }

  @Test
  void when_storage_cannot_be_asked_the_failure_propagates_and_nothing_changes() {
    StorageStatusEntity upload = pendingUpload(NOW.plusSeconds(600));
    when(storageStatusRepository.findByIdForUpdate(UPLOAD_ID)).thenReturn(Optional.of(upload));
    when(trackUserService.isOwner(TRACK_ID, OWNER_ID)).thenReturn(true);
    when(objectStorage.stat(any())).thenThrow(new StorageException("storage down"));

    assertThatThrownBy(() -> service.complete(UPLOAD_ID, OWNER_ID))
        .isInstanceOf(StorageException.class);

    assertThat(upload.getStatus()).isEqualTo(UploadStatus.PENDING);
    verifyNoInteractions(trackEventProducer);
  }

  @Test
  void a_repeat_reports_the_current_track_status_and_sends_nothing() {
    StorageStatusEntity upload = pendingUpload(NOW.plusSeconds(600));
    upload.setStatus(UploadStatus.COMPLETED);
    upload.getTrack().setTrackStatus(TrackStatus.READY);
    when(storageStatusRepository.findByIdForUpdate(UPLOAD_ID)).thenReturn(Optional.of(upload));
    when(trackUserService.isOwner(TRACK_ID, OWNER_ID)).thenReturn(true);

    CompleteUploadResponse response = service.complete(UPLOAD_ID, OWNER_ID);

    assertThat(response.status()).isEqualTo(TrackStatus.READY);
    verifyNoInteractions(trackEventProducer);
  }

  @Test
  void a_repeat_is_still_accepted_after_the_upload_url_expired() {
    StorageStatusEntity upload = pendingUpload(NOW.minusSeconds(3600));
    upload.setStatus(UploadStatus.COMPLETED);
    upload.getTrack().setTrackStatus(TrackStatus.ENCODING);
    when(storageStatusRepository.findByIdForUpdate(UPLOAD_ID)).thenReturn(Optional.of(upload));
    when(trackUserService.isOwner(TRACK_ID, OWNER_ID)).thenReturn(true);

    CompleteUploadResponse response = service.complete(UPLOAD_ID, OWNER_ID);

    assertThat(response.status()).isEqualTo(TrackStatus.ENCODING);
    verifyNoInteractions(trackEventProducer);
  }

  @Test
  void an_upload_that_was_never_completed_and_has_expired_is_409() {
    StorageStatusEntity upload = pendingUpload(NOW.minusSeconds(1));
    when(storageStatusRepository.findByIdForUpdate(UPLOAD_ID)).thenReturn(Optional.of(upload));
    when(trackUserService.isOwner(TRACK_ID, OWNER_ID)).thenReturn(true);

    assertThatThrownBy(() -> service.complete(UPLOAD_ID, OWNER_ID))
        .isInstanceOfSatisfying(
            ApiException.class, e -> assertThat(e.getCode()).isEqualTo(ErrorCode.UPLOAD_EXPIRED));

    assertThat(upload.getStatus()).isEqualTo(UploadStatus.PENDING);
    assertThat(upload.getTrack().getTrackStatus()).isEqualTo(TrackStatus.DRAFT);
    verifyNoInteractions(trackEventProducer);
  }

  @Test
  void someone_elses_upload_is_not_found_and_nothing_changes() {
    StorageStatusEntity upload = pendingUpload(NOW.plusSeconds(600));
    when(storageStatusRepository.findByIdForUpdate(UPLOAD_ID)).thenReturn(Optional.of(upload));
    when(trackUserService.isOwner(TRACK_ID, OTHER_ID)).thenReturn(false);

    assertThatThrownBy(() -> service.complete(UPLOAD_ID, OTHER_ID))
        .isInstanceOfSatisfying(
            NotFoundException.class,
            e -> assertThat(e.getCode()).isEqualTo(ErrorCode.UPLOAD_NOT_FOUND));

    assertThat(upload.getStatus()).isEqualTo(UploadStatus.PENDING);
    verifyNoInteractions(trackEventProducer);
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
  void a_pending_upload_whose_track_is_not_a_draft_is_an_internal_error_not_a_job() {
    StorageStatusEntity upload = pendingUpload(NOW.plusSeconds(600));
    upload.getTrack().setTrackStatus(TrackStatus.ENCODING);
    when(storageStatusRepository.findByIdForUpdate(UPLOAD_ID)).thenReturn(Optional.of(upload));
    when(trackUserService.isOwner(TRACK_ID, OWNER_ID)).thenReturn(true);

    assertThatThrownBy(() -> service.complete(UPLOAD_ID, OWNER_ID))
        .isInstanceOf(IllegalStateException.class);

    verify(trackEventProducer, never()).sendTrackProcessEvent(any());
  }

  // ---------------------------------------------------------------- reading an upload

  @Test
  void a_fresh_upload_is_pending_and_its_track_is_a_draft() {
    StorageStatusEntity upload = pendingUpload(NOW.plusSeconds(600));
    when(storageStatusRepository.findById(UPLOAD_ID)).thenReturn(Optional.of(upload));
    when(trackUserService.isOwner(TRACK_ID, OWNER_ID)).thenReturn(true);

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
    when(trackUserService.isOwner(TRACK_ID, OWNER_ID)).thenReturn(true);

    assertThat(service.get(UPLOAD_ID, OWNER_ID).status()).isEqualTo(UploadState.EXPIRED);
  }

  @Test
  void a_completed_upload_is_completed_even_after_its_expiry() {
    StorageStatusEntity upload = pendingUpload(NOW.minusSeconds(3600));
    upload.setStatus(UploadStatus.COMPLETED);
    upload.getTrack().setTrackStatus(TrackStatus.READY);
    when(storageStatusRepository.findById(UPLOAD_ID)).thenReturn(Optional.of(upload));
    when(trackUserService.isOwner(TRACK_ID, OWNER_ID)).thenReturn(true);

    UploadStatusResponse response = service.get(UPLOAD_ID, OWNER_ID);

    assertThat(response.status()).isEqualTo(UploadState.COMPLETED);
    assertThat(response.trackStatus()).isEqualTo(TrackStatus.READY);
  }

  @Test
  void reading_someone_elses_upload_is_not_found() {
    StorageStatusEntity upload = pendingUpload(NOW.plusSeconds(600));
    when(storageStatusRepository.findById(UPLOAD_ID)).thenReturn(Optional.of(upload));
    when(trackUserService.isOwner(TRACK_ID, OTHER_ID)).thenReturn(false);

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

  private static UserInfoEntity user(long id) {
    return new UserInfoEntity().setUserId(id).setDisplayName("User " + id);
  }

  private static StorageStatusEntity pendingUpload(Instant expiresAt) {
    TrackEntity track =
        new TrackEntity().setTrackId(TRACK_ID).setTitle("t").setTrackStatus(TrackStatus.DRAFT);
    return new StorageStatusEntity()
        .setId(UPLOAD_ID)
        .setS3Key("uploads/42/source")
        .setStatus(UploadStatus.PENDING)
        .setContentType("audio/mpeg")
        .setSizeBytes(1000L)
        .setExpiresAt(java.sql.Timestamp.from(expiresAt))
        .setTrack(track);
  }
}
