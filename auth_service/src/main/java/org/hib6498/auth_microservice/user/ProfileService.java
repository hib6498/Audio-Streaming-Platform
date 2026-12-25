package org.hib6498.auth_microservice.user;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import lombok.extern.slf4j.Slf4j;
import org.hib6498.auth_microservice.exceptions.ApiException;
import org.hib6498.auth_microservice.exceptions.ApiExceptionHandler.FieldIssue;
import org.hib6498.auth_microservice.exceptions.ErrorCode;
import org.hib6498.auth_microservice.exceptions.StorageException;
import org.hib6498.auth_microservice.exceptions.ValidationFailedException;
import org.hib6498.auth_microservice.store.ObjectStorage;
import org.hib6498.auth_microservice.store.StorageKey;
import org.hib6498.auth_microservice.store.StorageKeys;
import org.hib6498.auth_microservice.store.StoredObject;
import org.hib6498.auth_microservice.utils.AfterCommit;
import org.hib6498.auth_microservice.utils.ImageCaching;
import org.hib6498.auth_microservice.utils.ImageSignature;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/** The editable part of a user (description, avatar). Names and emails are not editable in v1. */
@Slf4j
@Service
public class ProfileService {
  static final int MAX_DESCRIPTION_LENGTH = 500;
  private static final Resource DEFAULT_AVATAR = new ClassPathResource("static/default-avatar.png");
  private static final List<String> ALLOWED_TYPES =
      List.of("image/jpeg", "image/png", "image/webp");

  private static final ImageCaching.Served DEFAULT_SERVED =
      new ImageCaching.Served(DEFAULT_AVATAR, MediaType.IMAGE_PNG);

  /** Change the name when the built-in image changes, so browsers fetch the new one. */
  private static final String DEFAULT_ETAG = ImageCaching.etagOf("default:avatar:v1");

  /**
   * A user's avatar. Its tag is known from the database alone; the image is fetched from storage
   * only when {@link #served()} is called, so a request that already has the current avatar never
   * causes a storage read, and the read happens after the transaction is over.
   */
  public record Avatar(String etag, Supplier<ImageCaching.Served> content) {
    public ImageCaching.Served served() {
      return content.get();
    }

    public Resource resource() {
      return served().resource();
    }

    public MediaType contentType() {
      return served().contentType();
    }

    /** An avatar whose image is already in hand. */
    public static Avatar fixed(String etag, Resource resource, MediaType type) {
      ImageCaching.Served served = new ImageCaching.Served(resource, type);
      return new Avatar(etag, () -> served);
    }
  }

  private final ProfileRepository profileRepository;
  private final UserRepository userRepository;
  private final UserService userService;
  private final ObjectStorage storage;
  private final long maxAvatarBytes;

  public ProfileService(
      ProfileRepository profileRepository,
      UserRepository userRepository,
      UserService userService,
      ObjectStorage storage,
      @Value("${uploads.avatar.max-size-bytes:5242880}") long maxAvatarBytes) {
    this.profileRepository = profileRepository;
    this.userRepository = userRepository;
    this.userService = userService;
    this.storage = storage;
    this.maxAvatarBytes = maxAvatarBytes;
  }

  @Transactional(readOnly = true)
  public String descriptionOf(Long userId) {
    return profileRepository.findById(userId).map(Profile::getDescription).orElse(null);
  }

  /** Null clears the description; a blank one is stored as none. */
  @Transactional
  public String updateDescription(Long userId, String description) {
    String value = description == null ? null : description.strip();
    if (value != null && value.length() > MAX_DESCRIPTION_LENGTH) {
      throw new ValidationFailedException(
          List.of(
              new FieldIssue(
                  "description", "must be at most " + MAX_DESCRIPTION_LENGTH + " characters")));
    }
    if (value != null && value.isEmpty()) value = null;

    profileOf(userId).setDescription(value);
    return value;
  }

  @Transactional
  public void replaceAvatar(Long userId, MultipartFile file) {
    String contentType = validate(file);
    Profile profile = profileOf(userId);

    String previous = profile.getProfilePic();
    StorageKey key =
        StorageKeys.avatar(userId, UUID.randomUUID(), ImageSignature.extensionOf(contentType));
    try (InputStream content = file.getInputStream()) {
      storage.put(key, content, file.getSize(), contentType);
    } catch (IOException e) {
      throw new StorageException("Could not read the uploaded avatar", e);
    }
    profile.setProfilePic(key.path());
    profileRepository.save(profile);

    if (previous != null) AfterCommit.run(() -> deleteQuietly(previous));
  }

  /** The user's avatar, or the default one; unknown user is USER_NOT_FOUND. */
  @Transactional(readOnly = true)
  public Avatar avatarOf(Long userId) {
    userService.loadUserById(userId);
    Optional<String> stored =
        profileRepository.findById(userId).map(Profile::getProfilePic).filter(n -> !n.isBlank());
    if (stored.isEmpty()) return new Avatar(DEFAULT_ETAG, () -> DEFAULT_SERVED);
    String path = stored.get();
    return new Avatar(ImageCaching.etagOf(path), ImageCaching.once(() -> load(userId, path)));
  }

  private ImageCaching.Served load(Long userId, String path) {
    Optional<byte[]> image = read(path);
    if (image.isPresent()) {
      return new ImageCaching.Served(new ByteArrayResource(image.get()), mediaTypeOf(path));
    }
    log.warn("Avatar {} of user {} is missing; serving the default", path, userId);
    return DEFAULT_SERVED;
  }

  /**
   * Avatars are small (limited by {@code uploads.avatar.max-size-bytes}), so they are read whole.
   */
  private Optional<byte[]> read(String path) {
    StorageKey key;
    try {
      key = new StorageKey(path);
    } catch (IllegalArgumentException e) {
      return Optional.empty(); // not something this service ever stored
    }
    Optional<StoredObject> stored = storage.get(key);
    if (stored.isEmpty()) return Optional.empty();
    try (StoredObject object = stored.get()) {
      return Optional.of(object.content().readAllBytes());
    } catch (IOException e) {
      throw new StorageException("Could not read the stored avatar", e);
    }
  }

  private Profile profileOf(Long userId) {
    return profileRepository
        .findById(userId)
        .orElseGet(() ->
            profileRepository.save(new Profile().setUser(userRepository.getReferenceById(userId))));
  }

  /** Returns the real content type: the one that gets stored and served. */
  private String validate(MultipartFile file) {
    if (file == null || file.isEmpty()) {
      throw new ValidationFailedException(List.of(new FieldIssue("file", "is required")));
    }
    if (file.getSize() > maxAvatarBytes) {
      throw new ApiException(
          ErrorCode.PAYLOAD_TOO_LARGE, "The avatar must not exceed " + maxAvatarBytes + " bytes.");
    }
    byte[] header;
    try (InputStream content = file.getInputStream()) {
      header = content.readNBytes(ImageSignature.HEADER_LENGTH);
    } catch (IOException e) {
      throw new StorageException("Could not read the uploaded avatar", e);
    }
    String detected =
        ImageSignature.detect(header)
            .filter(ALLOWED_TYPES::contains)
            .orElseThrow(this::unsupported);
    // The bytes and the declared type must agree: a mismatch means one of them is not telling the
    // truth.
    if (!detected.equals(declaredTypeOf(file))) throw unsupported();
    return detected;
  }

  private static String declaredTypeOf(MultipartFile file) {
    String declared = file.getContentType();
    return declared == null ? null : declared.split(";")[0].strip().toLowerCase(Locale.ROOT);
  }

  private ApiException unsupported() {
    return new ApiException(
        ErrorCode.UNSUPPORTED_MEDIA_TYPE,
        "The avatar must be one of "
            + String.join(", ", ALLOWED_TYPES)
            + ", and its content must match its declared type.");
  }

  private static MediaType mediaTypeOf(String fileName) {
    String lower = fileName.toLowerCase(Locale.ROOT);
    if (lower.endsWith(".png")) return MediaType.IMAGE_PNG;
    if (lower.endsWith(".webp")) return MediaType.parseMediaType("image/webp");
    return MediaType.IMAGE_JPEG;
  }

  private void deleteQuietly(String name) {
    try {
      storage.delete(new StorageKey(name));
    } catch (RuntimeException e) {
      log.warn("Could not delete replaced avatar {}", name, e);
    }
  }
}
