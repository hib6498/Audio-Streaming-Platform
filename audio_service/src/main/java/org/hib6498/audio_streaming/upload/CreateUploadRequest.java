package org.hib6498.audio_streaming.upload;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.Locale;

public record CreateUploadRequest(
    @NotBlank @Size(max = 255) String title,
    @NotBlank String contentType,
    @NotNull @Positive Long sizeBytes) {

  /** Normalised here so that validation and everything after it see the same values. */
  public CreateUploadRequest {
    title = title == null ? null : title.strip();
    contentType = contentType == null ? null : contentType.strip().toLowerCase(Locale.ROOT);
  }
}
