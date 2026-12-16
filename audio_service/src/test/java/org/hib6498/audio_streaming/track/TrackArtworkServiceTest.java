package org.hib6498.audio_streaming.track;

import org.hib6498.audio_streaming.track.domain.TrackStatus;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import org.hib6498.audio_streaming.exceptions.ApiException;
import org.hib6498.audio_streaming.exceptions.ApiExceptionHandler.FieldIssue;
import org.hib6498.audio_streaming.exceptions.ErrorCode;
import org.hib6498.audio_streaming.exceptions.ForbiddenException;
import org.hib6498.audio_streaming.exceptions.NotFoundException;
import org.hib6498.audio_streaming.exceptions.ValidationFailedException;
import org.hib6498.audio_streaming.store.ObjectStorage;
import org.hib6498.audio_streaming.store.StorageException;
import org.hib6498.audio_streaming.store.StorageKey;
import org.hib6498.audio_streaming.store.StoredObject;
import org.hib6498.audio_streaming.utils.ImageCaching;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.hib6498.audio_streaming.utils.NoTransactions;

/**
 * Entities are never passed to assertThat: their Lombok toString() is circular. The signatures are
 * real file headers, because the type check reads them.
 */
@ExtendWith(MockitoExtension.class)
class TrackArtworkServiceTest {

  private static final long TRACK_ID = 10L;
  private static final long OWNER_ID = 1L;
  private static final ArtworkLimits LIMITS =
      new ArtworkLimits(100L, List.of("image/jpeg", "image/png", "image/webp"));

  private static final byte[] PNG = {
    (byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 1
  };
  private static final byte[] JPEG = {
    (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 16, 1, 2
  };
  private static final byte[] GIF = "GIF89a..........".getBytes(StandardCharsets.ISO_8859_1);

  @Mock TrackService trackService;
  @Mock TrackQueryService trackQueryService;
  @Mock ObjectStorage objectStorage;

  final NoTransactions tx = new NoTransactions();
  TrackArtworkService service;

  @BeforeEach
  void setUp() {
    service =
        new TrackArtworkService(
            trackService, trackQueryService, objectStorage, LIMITS, tx.template());
  }

  // ---------------------------------------------------------------- reading

  @Test
  void a_track_without_artwork_gets_the_default_image() {
    when(trackQueryService.artworkOf(TRACK_ID, null)).thenReturn(ref(null, null));

    TrackArtworkService.Artwork artwork = service.get(TRACK_ID, null);

    assertThat(artwork.contentType()).isEqualTo(MediaType.IMAGE_PNG);
    assertThat(artwork.resource().exists()).isTrue();
    verifyNoInteractions(objectStorage);
  }

  @Test
  void a_track_with_artwork_gets_that_file_with_its_stored_content_type() throws Exception {
    when(trackQueryService.artworkOf(TRACK_ID, null))
        .thenReturn(ref("artwork/tracks/10/old.webp", "image/webp"));
    when(objectStorage.get(StorageKey.assets("artwork/tracks/10/old.webp")))
        .thenReturn(
            Optional.of(
                new StoredObject(new ByteArrayInputStream(new byte[] {1, 2, 3}), 3, "image/webp")));

    TrackArtworkService.Artwork artwork = service.get(TRACK_ID, null);

    assertThat(artwork.resource().getInputStream().readAllBytes()).containsExactly(1, 2, 3);
    assertThat(artwork.contentType()).isEqualTo(MediaType.parseMediaType("image/webp"));
  }

  @Test
  void artwork_that_has_gone_missing_from_storage_falls_back_to_the_default_image() {
    when(trackQueryService.artworkOf(TRACK_ID, null))
        .thenReturn(ref("artwork/tracks/10/gone.png", "image/png"));
    when(objectStorage.get(StorageKey.assets("artwork/tracks/10/gone.png")))
        .thenReturn(Optional.empty());

    TrackArtworkService.Artwork artwork = service.get(TRACK_ID, null);

    assertThat(artwork.contentType()).isEqualTo(MediaType.IMAGE_PNG);
    assertThat(artwork.resource().exists()).isTrue();
  }

  @Test
  void artwork_of_a_track_the_caller_may_not_see_is_not_found() {
    when(trackQueryService.artworkOf(TRACK_ID, 2L))
        .thenThrow(new NotFoundException(ErrorCode.TRACK_NOT_FOUND, "no"));

    assertThatThrownBy(() -> service.get(TRACK_ID, 2L)).isInstanceOf(NotFoundException.class);

    verifyNoInteractions(objectStorage);
  }

  // ---------------------------------------------------------------- replacing

  @Test
  void a_png_is_stored_under_a_server_chosen_key_with_its_real_type() {
    TrackEntity track = track(null, null);
    when(trackService.requireOwned(TRACK_ID, OWNER_ID)).thenReturn(track);

    service.replace(TRACK_ID, OWNER_ID, file("my cover.exe", "image/png", PNG));

    ArgumentCaptor<StorageKey> key = ArgumentCaptor.forClass(StorageKey.class);
    verify(objectStorage)
        .put(key.capture(), any(InputStream.class), eq((long) PNG.length), eq("image/png"));
    assertThat(key.getValue().area()).isEqualTo(StorageKey.Area.ASSETS);
    assertThat(key.getValue().path()).matches("artwork/tracks/10/[0-9a-f-]{36}\\.png");
    assertThat(track.getCoverArtKey()).isEqualTo(key.getValue().path());
    assertThat(track.getCoverArtContentType()).isEqualTo("image/png");
  }

  @Test
  void every_replacement_gets_a_new_key() {
    TrackEntity track = track(null, null);
    when(trackService.requireOwned(TRACK_ID, OWNER_ID)).thenReturn(track);

    service.replace(TRACK_ID, OWNER_ID, file("c.png", "image/png", PNG));
    String first = track.getCoverArtKey();
    service.replace(TRACK_ID, OWNER_ID, file("c.png", "image/png", PNG));

    assertThat(track.getCoverArtKey()).isNotEqualTo(first);
  }

  @Test
  void replacing_removes_the_previous_file() {
    TrackEntity track = track("artwork/tracks/10/old.jpg", "image/jpeg");
    when(trackService.requireOwned(TRACK_ID, OWNER_ID)).thenReturn(track);

    service.replace(TRACK_ID, OWNER_ID, file("c.png", "image/png", PNG));

    verify(objectStorage).delete(StorageKey.assets("artwork/tracks/10/old.jpg"));
  }

  @Test
  void a_failure_deleting_the_previous_file_does_not_fail_the_replacement() {
    TrackEntity track = track("artwork/tracks/10/old.jpg", "image/jpeg");
    when(trackService.requireOwned(TRACK_ID, OWNER_ID)).thenReturn(track);
    doThrow(new StorageException("storage down")).when(objectStorage).delete(any());

    service.replace(TRACK_ID, OWNER_ID, file("c.png", "image/png", PNG));

    assertThat(track.getCoverArtKey()).startsWith("artwork/tracks/10/").endsWith(".png");
  }

  @Test
  void when_storing_fails_the_track_keeps_its_current_artwork() {
    TrackEntity track = track("artwork/tracks/10/old.jpg", "image/jpeg");
    when(trackService.requireOwned(TRACK_ID, OWNER_ID)).thenReturn(track);
    doThrow(new StorageException("storage down"))
        .when(objectStorage)
        .put(any(), any(InputStream.class), eq((long) PNG.length), any());

    assertThatThrownBy(() -> service.replace(TRACK_ID, OWNER_ID, file("c.png", "image/png", PNG)))
        .isInstanceOf(StorageException.class);

    assertThat(track.getCoverArtKey()).isEqualTo("artwork/tracks/10/old.jpg");
    verify(objectStorage, never()).delete(any());
  }

  @Test
  void a_content_type_with_parameters_is_still_the_same_type() {
    TrackEntity track = track(null, null);
    when(trackService.requireOwned(TRACK_ID, OWNER_ID)).thenReturn(track);

    service.replace(TRACK_ID, OWNER_ID, file("c.jpg", "Image/JPEG; charset=binary", JPEG));

    assertThat(track.getCoverArtContentType()).isEqualTo("image/jpeg");
    assertThat(track.getCoverArtKey()).endsWith(".jpg");
  }

  @Test
  void a_file_whose_bytes_are_not_the_declared_type_is_415() {
    TrackEntity track = track(null, null);
    when(trackService.requireOwned(TRACK_ID, OWNER_ID)).thenReturn(track);

    assertThat(codeOf(() -> service.replace(TRACK_ID, OWNER_ID, file("c.png", "image/png", JPEG))))
        .isEqualTo(ErrorCode.UNSUPPORTED_MEDIA_TYPE);

    verifyNoInteractions(objectStorage);
    assertThat(track.getCoverArtKey()).isNull();
  }

  @Test
  void a_text_file_pretending_to_be_an_image_is_415() {
    when(trackService.requireOwned(TRACK_ID, OWNER_ID)).thenReturn(track(null, null));
    byte[] text = "not an image at all".getBytes(StandardCharsets.UTF_8);

    assertThat(codeOf(() -> service.replace(TRACK_ID, OWNER_ID, file("c.png", "image/png", text))))
        .isEqualTo(ErrorCode.UNSUPPORTED_MEDIA_TYPE);
  }

  @Test
  void a_real_image_of_a_type_we_do_not_accept_is_415() {
    when(trackService.requireOwned(TRACK_ID, OWNER_ID)).thenReturn(track(null, null));

    assertThat(codeOf(() -> service.replace(TRACK_ID, OWNER_ID, file("c.gif", "image/gif", GIF))))
        .isEqualTo(ErrorCode.UNSUPPORTED_MEDIA_TYPE);
  }

  @Test
  void a_missing_declared_type_is_415() {
    when(trackService.requireOwned(TRACK_ID, OWNER_ID)).thenReturn(track(null, null));

    assertThat(codeOf(() -> service.replace(TRACK_ID, OWNER_ID, file("c.png", null, PNG))))
        .isEqualTo(ErrorCode.UNSUPPORTED_MEDIA_TYPE);
  }

  @Test
  void a_file_over_the_size_limit_is_413_before_anything_is_read() {
    when(trackService.requireOwned(TRACK_ID, OWNER_ID)).thenReturn(track(null, null));
    byte[] big = new byte[101];
    System.arraycopy(PNG, 0, big, 0, PNG.length);

    assertThat(codeOf(() -> service.replace(TRACK_ID, OWNER_ID, file("c.png", "image/png", big))))
        .isEqualTo(ErrorCode.PAYLOAD_TOO_LARGE);

    verifyNoInteractions(objectStorage);
  }

  @Test
  void a_missing_or_empty_file_is_422_naming_the_field() {
    when(trackService.requireOwned(TRACK_ID, OWNER_ID)).thenReturn(track(null, null));

    for (MockMultipartFile missing :
        new MockMultipartFile[] {null, file("c.png", "image/png", new byte[0])}) {
      assertThatThrownBy(() -> service.replace(TRACK_ID, OWNER_ID, missing))
          .isInstanceOfSatisfying(
              ValidationFailedException.class,
              e -> assertThat(e.getErrors()).extracting(FieldIssue::field).containsExactly("file"));
    }
    verifyNoInteractions(objectStorage);
  }

  @Test
  void someone_who_may_not_change_the_track_reaches_neither_validation_nor_storage() {
    when(trackService.requireOwned(TRACK_ID, 2L)).thenThrow(new ForbiddenException("no"));

    assertThatThrownBy(() -> service.replace(TRACK_ID, 2L, file("c.png", "image/png", PNG)))
        .isInstanceOf(ForbiddenException.class);

    verifyNoInteractions(objectStorage);
  }

  // ---------------------------------------------------------------- transactions around storage

  @Test
  void the_file_is_stored_with_no_transaction_open() {
    when(trackService.requireOwned(TRACK_ID, OWNER_ID)).thenReturn(track(null, null));
    doAnswer(
            call -> {
              assertThat(tx.isOpen()).as("a transaction is open while storing").isFalse();
              return null;
            })
        .when(objectStorage)
        .put(any(), any(InputStream.class), eq((long) PNG.length), any());

    service.replace(TRACK_ID, OWNER_ID, file("c.png", "image/png", PNG));

    verify(objectStorage).put(any(), any(InputStream.class), eq((long) PNG.length), any());
    assertThat(tx.started()).as("one to authorize, one to change the row").isEqualTo(2);
  }

  @Test
  void the_previous_file_is_removed_only_after_the_row_has_changed() {
    TrackEntity track = track("artwork/tracks/10/old.jpg", "image/jpeg");
    when(trackService.requireOwned(TRACK_ID, OWNER_ID)).thenReturn(track);
    doAnswer(
            call -> {
              assertThat(tx.isOpen()).isFalse();
              assertThat(track.getCoverArtKey()).startsWith("artwork/tracks/10/").endsWith(".png");
              return null;
            })
        .when(objectStorage)
        .delete(StorageKey.assets("artwork/tracks/10/old.jpg"));

    service.replace(TRACK_ID, OWNER_ID, file("c.png", "image/png", PNG));

    verify(objectStorage).delete(StorageKey.assets("artwork/tracks/10/old.jpg"));
  }

  @Test
  void when_the_track_is_gone_by_the_time_the_row_is_changed_the_new_file_is_removed_again() {
    TrackEntity track = track("artwork/tracks/10/old.jpg", "image/jpeg");
    when(trackService.requireOwned(TRACK_ID, OWNER_ID))
        .thenReturn(track)
        .thenThrow(new NotFoundException(ErrorCode.TRACK_NOT_FOUND, "gone"));

    assertThatThrownBy(() -> service.replace(TRACK_ID, OWNER_ID, file("c.png", "image/png", PNG)))
        .isInstanceOf(NotFoundException.class);

    ArgumentCaptor<StorageKey> stored = ArgumentCaptor.forClass(StorageKey.class);
    verify(objectStorage).put(stored.capture(), any(InputStream.class), anyLong(), any());
    verify(objectStorage).delete(stored.getValue());
    verify(objectStorage, never()).delete(StorageKey.assets("artwork/tracks/10/old.jpg"));
    assertThat(track.getCoverArtKey()).isEqualTo("artwork/tracks/10/old.jpg");
  }

  @Test
  void reading_the_artwork_asks_the_database_first_and_storage_with_no_transaction() {
    when(trackQueryService.artworkOf(TRACK_ID, null))
        .thenReturn(ref("artwork/tracks/10/a.png", "image/png"));
    when(objectStorage.get(StorageKey.assets("artwork/tracks/10/a.png")))
        .thenAnswer(
            call -> {
              assertThat(tx.isOpen()).isFalse();
              return Optional.empty();
            });

    service.get(TRACK_ID, null).served(); // the file is fetched only when it is needed

    assertThat(tx.started()).isZero();
  }

  // ---------------------------------------------------------------- helpers

  private static ErrorCode codeOf(Runnable call) {
    try {
      call.run();
    } catch (ApiException e) {
      return e.getCode();
    }
    throw new AssertionError("expected an ApiException");
  }

  private static MockMultipartFile file(String name, String contentType, byte[] bytes) {
    return new MockMultipartFile("file", name, contentType, bytes);
  }

  private static TrackQueryService.ArtworkRef ref(String key, String contentType) {
    return new TrackQueryService.ArtworkRef(key, contentType, true);
  }

  private static TrackEntity track(String coverArt, String coverArtContentType) {
    return new TrackEntity()
        .setTrackId(TRACK_ID)
        .setTitle("t")
        .setTrackStatus(TrackStatus.READY)
        .setCoverArtKey(coverArt)
        .setCoverArtContentType(coverArtContentType);
  }

  @Test
  void the_tag_comes_from_the_storage_key_and_nothing_is_read_until_the_image_is_asked_for() {
    when(trackQueryService.artworkOf(TRACK_ID, null))
        .thenReturn(ref("artwork/tracks/10/a.png", "image/png"));

    TrackArtworkService.Artwork artwork = service.get(TRACK_ID, null);

    assertThat(artwork.etag()).isEqualTo(ImageCaching.etagOf("artwork/tracks/10/a.png"));
    assertThat(artwork.publicToAll()).isTrue();
    verifyNoInteractions(objectStorage); // a request that already has this tag never reads storage
  }

  @Test
  void a_new_upload_has_a_new_tag() {
    when(trackQueryService.artworkOf(TRACK_ID, null))
        .thenReturn(ref("artwork/tracks/10/a.png", "image/png"))
        .thenReturn(ref("artwork/tracks/10/b.png", "image/png"));

    String before = service.get(TRACK_ID, null).etag();
    String after = service.get(TRACK_ID, null).etag();

    assertThat(after).isNotEqualTo(before);
  }

  @Test
  void the_built_in_artwork_has_one_tag_and_reads_no_storage() {
    when(trackQueryService.artworkOf(TRACK_ID, null)).thenReturn(ref(null, null));

    TrackArtworkService.Artwork first = service.get(TRACK_ID, null);
    TrackArtworkService.Artwork second = service.get(TRACK_ID, null);

    assertThat(first.etag()).isEqualTo(second.etag());
    assertThat(first.resource().exists()).isTrue();
    verifyNoInteractions(objectStorage);
  }

  @Test
  void whether_everyone_may_cache_it_comes_from_the_track() {
    when(trackQueryService.artworkOf(TRACK_ID, OWNER_ID))
        .thenReturn(new TrackQueryService.ArtworkRef("artwork/tracks/10/a.png", "image/png", false));

    assertThat(service.get(TRACK_ID, OWNER_ID).publicToAll()).isFalse();
  }
}
