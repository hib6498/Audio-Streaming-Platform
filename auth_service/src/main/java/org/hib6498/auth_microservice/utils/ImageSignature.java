package org.hib6498.auth_microservice.utils;

import java.util.Optional;

/**
 * Recognises an image by its first bytes, because the declared content type is the client's word.
 */
public final class ImageSignature {
  /** Enough bytes to tell every supported format apart. */
  public static final int HEADER_LENGTH = 12;

  private ImageSignature() {}

  public static Optional<String> detect(byte[] header) {
    if (startsWith(header, 0, 0xFF, 0xD8, 0xFF)) return Optional.of("image/jpeg");
    if (startsWith(header, 0, 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A)) {
      return Optional.of("image/png");
    }
    if (startsWith(header, 0, 'R', 'I', 'F', 'F') && startsWith(header, 8, 'W', 'E', 'B', 'P')) {
      return Optional.of("image/webp");
    }
    return Optional.empty();
  }

  public static String extensionOf(String contentType) {
    return switch (contentType) {
      case "image/jpeg" -> "jpg";
      case "image/png" -> "png";
      case "image/webp" -> "webp";
      default -> throw new IllegalArgumentException("Not a supported image type: " + contentType);
    };
  }

  private static boolean startsWith(byte[] bytes, int offset, int... expected) {
    if (bytes.length < offset + expected.length) return false;
    for (int i = 0; i < expected.length; i++) {
      if ((bytes[offset + i] & 0xFF) != expected[i]) return false;
    }
    return true;
  }
}
