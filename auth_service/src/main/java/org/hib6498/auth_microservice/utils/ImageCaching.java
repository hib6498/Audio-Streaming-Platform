package org.hib6498.auth_microservice.utils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.function.Supplier;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

/**
 * HTTP caching for stored images (track artwork, playlist artwork, avatars). Identical in both
 * services (a copy guard enforces that).
 *
 * <p>The validator is an ETag made from the image's storage key. A new upload always gets a new
 * key, so the tag changes exactly when the image does, and it can be worked out from the database
 * alone: a client that already has the image gets {@code 304} without the file being read.
 *
 * <p>An image anyone may see is cached for {@link #PUBLIC_MAX_AGE} by browsers and shared caches; a
 * replaced image therefore shows up at most that late. An image only some people may see (the
 * artwork of a track that is not yet published) is never kept without asking again.
 */
public final class ImageCaching {
  /** How long a public image may be shown without asking again. */
  static final Duration PUBLIC_MAX_AGE = Duration.ofSeconds(60);

  private ImageCaching() {}

  /** An image and what kind it is. */
  public record Served(Resource resource, MediaType contentType) {}

  /**
   * The ETag for the file stored under this key (or for a built-in image: pass a name such as
   * {@code default:avatar:v1} and change it when the image changes). The key itself is not
   * revealed.
   */
  public static String etagOf(String storageKey) {
    try {
      byte[] digest =
          MessageDigest.getInstance("SHA-256").digest(storageKey.getBytes(StandardCharsets.UTF_8));
      return "\"" + HexFormat.of().formatHex(digest, 0, 16) + "\"";
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("Every Java platform has SHA-256", e);
    }
  }

  /** True if the request already has this version ({@code If-None-Match}, weak tags included). */
  public static boolean notModified(HttpHeaders requestHeaders, String etag) {
    for (String candidate : requestHeaders.getIfNoneMatch()) {
      String tag = candidate.trim();
      if (tag.equals("*")) return true;
      if (tag.startsWith("W/")) tag = tag.substring(2);
      if (tag.equals(etag)) return true;
    }
    return false;
  }

  public static ResponseEntity<Resource> notModifiedResponse(String etag, boolean publicToAll) {
    return ResponseEntity.status(HttpStatus.NOT_MODIFIED)
        .eTag(etag)
        .cacheControl(cacheControl(publicToAll))
        .build();
  }

  public static ResponseEntity<Resource> ok(String etag, boolean publicToAll, Served served) {
    return ResponseEntity.ok()
        .eTag(etag)
        .cacheControl(cacheControl(publicToAll))
        .contentType(served.contentType())
        .body(served.resource());
  }

  /** The supplier's value, worked out the first time it is asked for and then kept. */
  public static <T> Supplier<T> once(Supplier<T> supplier) {
    return new Supplier<>() {
      private T value;
      private boolean done;

      @Override
      public synchronized T get() {
        if (!done) {
          value = supplier.get();
          done = true;
        }
        return value;
      }
    };
  }

  private static CacheControl cacheControl(boolean publicToAll) {
    return publicToAll
        ? CacheControl.maxAge(PUBLIC_MAX_AGE).cachePublic()
        : CacheControl.noCache().cachePrivate();
  }
}
