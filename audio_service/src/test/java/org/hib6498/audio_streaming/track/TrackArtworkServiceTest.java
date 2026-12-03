package org.hib6498.audio_streaming.track;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.util.List;
import org.hib6498.audio_streaming.exceptions.ApiException;
import org.hib6498.audio_streaming.exceptions.ApiExceptionHandler.FieldIssue;
import org.hib6498.audio_streaming.exceptions.ErrorCode;
import org.hib6498.audio_streaming.exceptions.ForbiddenException;
import org.hib6498.audio_streaming.exceptions.NotFoundException;
import org.hib6498.audio_streaming.exceptions.ValidationFailedException;
import org.hib6498.audio_streaming.store.StorageException;
import org.hib6498.audio_streaming.store.StorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;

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
  @Mock StorageService storageService;

  TrackArtworkService service;

  @BeforeEach
  void setUp() {
    service = new TrackArtworkService(trackService, trackQueryService, storageService, LIMITS);
  }

  // ---------------------------------------------------------------- reading

  @Test
  void a_track_without_artwork_gets_the_default_image() {
    when(trackQueryService.findVisible(TRACK_ID, null)).thenReturn(track(null, null));

    TrackArtworkService.Artwork artwork = service.get(TRACK_ID, null);

    assertThat(artwork.contentType()).isEqualTo(MediaType.IMAGE_PNG);
    assertThat(artwork.resource().exists()).isTrue();
    verifyNoInteractions(storageService);
  }

  @Test
  void a_track_with_artwork_gets_that_file_with_its_stored_content_type() {
    when(trackQueryService.findVisible(TRACK_ID, null))
        .thenReturn(track("/art/cover.webp", "image/webp"));
    ByteArrayResource file = new ByteArrayResource(new byte[] {1});
    when(storageService.loadAsResource("/art/cover.webp")).thenReturn(file);

    TrackArtworkService.Artwork artwork = service.get(TRACK_ID, null);

    assertThat(artwork.resource()).isSameAs(file);
    assertThat(artwork.contentType()).isEqualTo(MediaType.parseMediaType("image/webp"));
  }

  @Test
  void artwork_of_a_track_the_caller_may_not_see_is_not_found() {
    when(trackQueryService.findVisible(TRACK_ID, 2L))
        .thenThrow(new NotFoundException(ErrorCode.TRACK_NOT_FOUND, "no"));

    assertThatThrownBy(() -> service.get(TRACK_ID, 2L)).isInstanceOf(NotFoundException.class);

    verifyNoInteractions(storageService);
  }

  // ---------------------------------------------------------------- replacing

  @Test
  void a_png_is_stored_with_a_server_chosen_extension_and_its_real_type() {
    TrackEntity track = track(null, null);
    when(trackService.requireOwned(TRACK_ID, OWNER_ID)).thenReturn(track);
    when(storageService.saveArtwork(any(), eq("png"))).thenReturn("/art/new.png");

    service.replace(TRACK_ID, OWNER_ID, file("my cover.exe", "image/png", PNG));

    assertThat(track.getCoverArt()).isEqualTo("/art/new.png");
    assertThat(track.getCoverArtContentType()).isEqualTo("image/png");
  }

  @Test
  void replacing_removes_the_previous_file() {
    TrackEntity track = track("/art/old.jpg", "image/jpeg");
    when(trackService.requireOwned(TRACK_ID, OWNER_ID)).thenReturn(track);
    when(storageService.saveArtwork(any(), eq("png"))).thenReturn("/art/new.png");

    service.replace(TRACK_ID, OWNER_ID, file("c.png", "image/png", PNG));

    verify(storageService).deleteArtwork("/art/old.jpg");
  }

  @Test
  void a_failure_deleting_the_previous_file_does_not_fail_the_replacement() {
    TrackEntity track = track("/art/old.jpg", "image/jpeg");
    when(trackService.requireOwned(TRACK_ID, OWNER_ID)).thenReturn(track);
    when(storageService.saveArtwork(any(), eq("png"))).thenReturn("/art/new.png");
    doThrow(new StorageException("disk")).when(storageService).deleteArtwork("/art/old.jpg");

    service.replace(TRACK_ID, OWNER_ID, file("c.png", "image/png", PNG));

    assertThat(track.getCoverArt()).isEqualTo("/art/new.png");
  }

  @Test
  void a_content_type_with_parameters_is_still_the_same_type() {
    TrackEntity track = track(null, null);
    when(trackService.requireOwned(TRACK_ID, OWNER_ID)).thenReturn(track);
    when(storageService.saveArtwork(any(), eq("jpg"))).thenReturn("/art/new.jpg");

    service.replace(TRACK_ID, OWNER_ID, file("c.jpg", "Image/JPEG; charset=binary", JPEG));

    assertThat(track.getCoverArtContentType()).isEqualTo("image/jpeg");
  }

  @Test
  void a_file_whose_bytes_are_not_the_declared_type_is_415() {
    TrackEntity track = track(null, null);
    when(trackService.requireOwned(TRACK_ID, OWNER_ID)).thenReturn(track);

    assertThat(codeOf(() -> service.replace(TRACK_ID, OWNER_ID, file("c.png", "image/png", JPEG))))
        .isEqualTo(ErrorCode.UNSUPPORTED_MEDIA_TYPE);

    verifyNoInteractions(storageService);
    assertThat(track.getCoverArt()).isNull();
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

    verifyNoInteractions(storageService);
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
    verifyNoInteractions(storageService);
  }

  @Test
  void someone_who_may_not_change_the_track_reaches_neither_validation_nor_storage() {
    when(trackService.requireOwned(TRACK_ID, 2L)).thenThrow(new ForbiddenException("no"));

    assertThatThrownBy(() -> service.replace(TRACK_ID, 2L, file("c.png", "image/png", PNG)))
        .isInstanceOf(ForbiddenException.class);

    verifyNoInteractions(storageService);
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

  private static TrackEntity track(String coverArt, String coverArtContentType) {
    return new TrackEntity()
        .setTrackId(TRACK_ID)
        .setTitle("t")
        .setTrackStatus(TrackStatus.READY)
        .setCoverArt(coverArt)
        .setCoverArtContentType(coverArtContentType);
  }
}
