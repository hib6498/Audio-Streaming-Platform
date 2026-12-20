package org.hib6498.audio_streaming.track;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import lombok.extern.slf4j.Slf4j;
import org.hib6498.audio_streaming.exceptions.ApiException;
import org.hib6498.audio_streaming.exceptions.ApiExceptionHandler.FieldIssue;
import org.hib6498.audio_streaming.exceptions.ErrorCode;
import org.hib6498.audio_streaming.exceptions.ValidationFailedException;
import org.hib6498.audio_streaming.store.ObjectStorage;
import org.hib6498.audio_streaming.store.StorageException;
import org.hib6498.audio_streaming.store.StorageKey;
import org.hib6498.audio_streaming.store.StorageKeys;
import org.hib6498.audio_streaming.store.StoredObject;
import org.hib6498.audio_streaming.utils.ImageCaching;
import org.hib6498.audio_streaming.utils.ImageSignature;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

@Slf4j
@Service
public class TrackArtworkService {
  private static final Resource DEFAULT_ARTWORK =
      new ClassPathResource("static/music-note-nobg.png");

  private static final ImageCaching.Served DEFAULT_SERVED =
      new ImageCaching.Served(DEFAULT_ARTWORK, MediaType.IMAGE_PNG);

  /** Change the name when the built-in image changes, so browsers fetch the new one. */
  private static final String DEFAULT_ETAG = ImageCaching.etagOf("default:track-artwork:v1");

  /**
   * A track's artwork: its tag and who may cache it are known from the database alone; the image
   * itself is fetched from storage only when {@link #served()} is called, so a request that already
   * has the current image never causes a storage read.
   */
  public record Artwork(String etag, boolean publicToAll, Supplier<ImageCaching.Served> content) {
    public ImageCaching.Served served() {
      return content.get();
    }

    public Resource resource() {
      return served().resource();
    }

    public MediaType contentType() {
      return served().contentType();
    }

    /** An artwork whose image is already in hand. */
    public static Artwork fixed(
        String etag, boolean publicToAll, Resource resource, MediaType type) {
      ImageCaching.Served served = new ImageCaching.Served(resource, type);
      return new Artwork(etag, publicToAll, () -> served);
    }
  }

  private final TrackService trackService;
  private final TrackQueryService trackQueryService;
  private final ObjectStorage objectStorage;
  private final ArtworkLimits limits;
  private final TransactionTemplate transaction;

  public TrackArtworkService(
      TrackService trackService,
      TrackQueryService trackQueryService,
      ObjectStorage objectStorage,
      ArtworkLimits limits,
      TransactionTemplate transaction) {
    this.trackService = trackService;
    this.trackQueryService = trackQueryService;
    this.objectStorage = objectStorage;
    this.limits = limits;
    this.transaction = transaction;
  }

  /**
   * {@code callerId} is null for an anonymous caller. The database is asked first (which file, if
   * the caller may see the track); the file is fetched afterwards, with no connection held.
   */
  public Artwork get(Long trackId, Long callerId) {
    TrackQueryService.ArtworkRef ref = trackQueryService.artworkOf(trackId, callerId);
    if (ref.key() == null) {
      return new Artwork(DEFAULT_ETAG, ref.publicToAll(), () -> DEFAULT_SERVED);
    }
    return new Artwork(
        ImageCaching.etagOf(ref.key()),
        ref.publicToAll(),
        ImageCaching.once(() -> load(trackId, ref)));
  }

  private ImageCaching.Served load(Long trackId, TrackQueryService.ArtworkRef ref) {
    Optional<byte[]> stored = read(StorageKey.assets(ref.key()));
    if (stored.isEmpty()) {
      log.warn(
          "Artwork {} of track {} is missing from storage; serving the default",
          ref.key(),
          trackId);
      return DEFAULT_SERVED;
    }
    return new ImageCaching.Served(
        new ByteArrayResource(stored.get()), MediaType.parseMediaType(ref.contentType()));
  }

  /**
   * Replaces the artwork. The file goes to storage with no transaction open, so a slow store never
   * holds a database connection, and the row only changes once the new file is safely there:
   *
   * <ol>
   *   <li>authorize (a stranger reaches neither validation nor storage), then validate;
   *   <li>store the new file under a new key;
   *   <li>in one short transaction, authorize again (the track may be gone or changed hands) and
   *       point the row at the new key; if that fails the new file is removed again;
   *   <li>once that has committed, remove the previous file.
   * </ol>
   */
  public void replace(Long trackId, Long callerId, MultipartFile file) {
    transaction.executeWithoutResult(status -> trackService.requireOwned(trackId, callerId));
    String contentType = validate(file);

    StorageKey key =
        StorageKeys.trackArtwork(
            trackId, UUID.randomUUID(), ImageSignature.extensionOf(contentType));
    store(file, key, contentType);

    String previous;
    try {
      previous =
          transaction.execute(status -> {
            TrackEntity track = trackService.requireOwned(trackId, callerId);
            String old = track.getCoverArtKey();
            track.setCoverArtKey(key.path()).setCoverArtContentType(contentType);
            return old;
          });
    } catch (RuntimeException e) {
      // The row was not changed, so the file just written belongs to nobody.
      deleteQuietly(key.path());
      throw e;
    }
    if (previous != null) deleteQuietly(previous);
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

  private void store(MultipartFile file, StorageKey key, String contentType) {
    try (InputStream content = file.getInputStream()) {
      objectStorage.put(key, content, file.getSize(), contentType);
    } catch (IOException e) {
      throw new StorageException("Failed to read the uploaded artwork", e);
    }
  }

  /**
   * Artwork is small (limited by {@link ArtworkLimits}), so it is read whole and the stream closed.
   */
  private Optional<byte[]> read(StorageKey key) {
    Optional<StoredObject> stored = objectStorage.get(key);
    if (stored.isEmpty()) return Optional.empty();
    try (StoredObject object = stored.get()) {
      return Optional.of(object.content().readAllBytes());
    } catch (IOException e) {
      throw new StorageException("Failed to read the stored artwork", e);
    }
  }

  private static byte[] readHeader(MultipartFile file) {
    try (InputStream content = file.getInputStream()) {
      return content.readNBytes(ImageSignature.HEADER_LENGTH);
    } catch (IOException e) {
      throw new StorageException("Failed to read the uploaded artwork", e);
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

  private void deleteQuietly(String artworkKey) {
    try {
      objectStorage.delete(StorageKey.assets(artworkKey));
    } catch (RuntimeException e) {
      log.warn("Could not delete replaced artwork {}", artworkKey, e);
    }
  }
}
