package org.hib6498.audio_streaming.track;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Locale;
import lombok.extern.slf4j.Slf4j;
import org.hib6498.audio_streaming.exceptions.ApiException;
import org.hib6498.audio_streaming.exceptions.ApiExceptionHandler.FieldIssue;
import org.hib6498.audio_streaming.exceptions.ErrorCode;
import org.hib6498.audio_streaming.exceptions.ValidationFailedException;
import org.hib6498.audio_streaming.store.StorageException;
import org.hib6498.audio_streaming.store.StorageService;
import org.hib6498.audio_streaming.utils.AfterCommit;
import org.hib6498.audio_streaming.utils.ImageSignature;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Slf4j
@Service
public class TrackArtworkService {
  private static final Resource DEFAULT_ARTWORK =
      new ClassPathResource("static/music-note-nobg.png");

  public record Artwork(Resource resource, MediaType contentType) {}

  private final TrackService trackService;
  private final TrackQueryService trackQueryService;
  private final StorageService storageService;
  private final ArtworkLimits limits;

  public TrackArtworkService(
      TrackService trackService,
      TrackQueryService trackQueryService,
      StorageService storageService,
      ArtworkLimits limits) {
    this.trackService = trackService;
    this.trackQueryService = trackQueryService;
    this.storageService = storageService;
    this.limits = limits;
  }

  /** {@code callerId} is null for an anonymous caller. */
  @Transactional(readOnly = true)
  public Artwork get(Long trackId, Long callerId) {
    TrackEntity track = trackQueryService.findVisible(trackId, callerId);
    if (track.getCoverArt() == null) {
      return new Artwork(DEFAULT_ARTWORK, MediaType.IMAGE_PNG);
    }
    return new Artwork(
        storageService.loadAsResource(track.getCoverArt()),
        MediaType.parseMediaType(track.getCoverArtContentType()));
  }

  @Transactional
  public void replace(Long trackId, Long callerId, MultipartFile file) {
    TrackEntity track = trackService.requireOwned(trackId, callerId);
    String contentType = validate(file);

    String previous = track.getCoverArt();
    track.setCoverArt(save(file, contentType)).setCoverArtContentType(contentType);

    if (previous != null) AfterCommit.run(() -> deleteQuietly(previous));
  }

  /** Returns the real content type, which is the one that gets stored and served. */
  private String validate(MultipartFile file) {
    if (file == null || file.isEmpty()) {
      throw new ValidationFailedException(List.of(new FieldIssue("file", "is required")));
    }
    if (file.getSize() > limits.maxSizeBytes()) {
      throw new ApiException(
          ErrorCode.PAYLOAD_TOO_LARGE,
          "The artwork must not exceed " + limits.maxSizeBytes() + " bytes.");
    }

    String detected =
        ImageSignature.detect(readHeader(file))
            .filter(limits.allowedContentTypes()::contains)
            .orElseThrow(this::unsupported);
    // The header and the bytes must agree: a mismatch means one of them is not telling the truth.
    if (!detected.equals(declaredTypeOf(file))) throw unsupported();
    return detected;
  }

  private String save(MultipartFile file, String contentType) {
    try (InputStream content = file.getInputStream()) {
      return storageService.saveArtwork(content, ImageSignature.extensionOf(contentType));
    } catch (IOException e) {
      throw new StorageException("Failed to read the uploaded artwork");
    }
  }

  private static byte[] readHeader(MultipartFile file) {
    try (InputStream content = file.getInputStream()) {
      return content.readNBytes(ImageSignature.HEADER_LENGTH);
    } catch (IOException e) {
      throw new StorageException("Failed to read the uploaded artwork");
    }
  }

  private static String declaredTypeOf(MultipartFile file) {
    String declared = file.getContentType();
    if (declared == null) return null;
    return declared.split(";")[0].strip().toLowerCase(Locale.ROOT);
  }

  private ApiException unsupported() {
    return new ApiException(
        ErrorCode.UNSUPPORTED_MEDIA_TYPE,
        "The artwork must be one of "
            + String.join(", ", limits.allowedContentTypes())
            + ", and its content must match its declared type.");
  }

  private void deleteQuietly(String artworkLocation) {
    try {
      storageService.deleteArtwork(artworkLocation);
    } catch (RuntimeException e) {
      log.warn("Could not delete replaced artwork {}", artworkLocation, e);
    }
  }
}
