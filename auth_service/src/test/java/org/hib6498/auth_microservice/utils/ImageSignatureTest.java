package org.hib6498.auth_microservice.utils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.util.Optional;
import org.hib6498.common.utils.ImageSignature;
import org.junit.jupiter.api.Test;

class ImageSignatureTest {

  @Test
  void a_jpeg_is_recognised_by_its_start_of_image_marker() {
    byte[] jpeg = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 16, 'J', 'F', 'I', 'F'};

    assertThat(ImageSignature.detect(jpeg)).contains("image/jpeg");
  }

  @Test
  void a_png_is_recognised_by_its_eight_byte_signature() {
    byte[] png = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 13};

    assertThat(ImageSignature.detect(png)).contains("image/png");
  }

  @Test
  void a_webp_needs_both_riff_and_webp_markers() {
    byte[] webp = "RIFF\u0000\u0000\u0000\u0000WEBPVP8 ".getBytes(StandardCharsets.ISO_8859_1);
    byte[] wav = "RIFF\u0000\u0000\u0000\u0000WAVEfmt ".getBytes(StandardCharsets.ISO_8859_1);

    assertThat(ImageSignature.detect(webp)).contains("image/webp");
    assertThat(ImageSignature.detect(wav)).isEmpty();
  }

  @Test
  void anything_else_is_not_an_image_we_accept() {
    assertThat(ImageSignature.detect("GIF89a......".getBytes(StandardCharsets.ISO_8859_1)))
        .isEqualTo(Optional.empty());
    assertThat(ImageSignature.detect("<svg></svg>".getBytes(StandardCharsets.UTF_8))).isEmpty();
    assertThat(ImageSignature.detect("just text".getBytes(StandardCharsets.UTF_8))).isEmpty();
  }

  @Test
  void a_file_too_short_to_hold_a_signature_is_not_an_image() {
    assertThat(ImageSignature.detect(new byte[0])).isEmpty();
    assertThat(ImageSignature.detect(new byte[] {(byte) 0xFF, (byte) 0xD8})).isEmpty();
    assertThat(ImageSignature.detect("RIFF".getBytes(StandardCharsets.ISO_8859_1))).isEmpty();
  }

  @Test
  void the_file_extension_follows_the_detected_type() {
    assertThat(ImageSignature.extensionOf("image/jpeg")).isEqualTo("jpg");
    assertThat(ImageSignature.extensionOf("image/png")).isEqualTo("png");
    assertThat(ImageSignature.extensionOf("image/webp")).isEqualTo("webp");
    assertThatThrownBy(() -> ImageSignature.extensionOf("image/gif"))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
