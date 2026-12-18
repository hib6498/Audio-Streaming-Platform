package org.hib6498.audio_streaming.upload;

import java.time.Duration;
import java.util.List;
import org.hib6498.audio_streaming.upload.domain.UploadPolicy;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** What an audio upload may be. Defaults apply when nothing is configured. */
@ConfigurationProperties(prefix = "uploads.audio")
public record AudioUploadLimits(
    @DefaultValue({"209715200"}) long maxSizeBytes,
    @DefaultValue({
          "audio/mpeg",
          "audio/ogg",
          "audio/flac",
          "audio/wav",
          "audio/mp4",
          "audio/aac",
          "audio/opus"
        })
        List<String> allowedContentTypes,
    @DefaultValue("20m") Duration uploadValidity) {

  /** The longest a signed link can work: the store does not sign for more than a week. */
  static final Duration LONGEST_VALIDITY = Duration.ofDays(7);

  @ConstructorBinding
  public AudioUploadLimits {
    if (uploadValidity.isNegative()
        || uploadValidity.isZero()
        || uploadValidity.compareTo(LONGEST_VALIDITY) > 0) {
      throw new IllegalArgumentException(
          "uploads.audio.upload-validity must be above zero and at most 7 days, but is "
              + uploadValidity);
    }
  }

  /** The limits with the usual 20 minutes to send the file. */
  public AudioUploadLimits(long maxSizeBytes, List<String> allowedContentTypes) {
    this(maxSizeBytes, allowedContentTypes, Duration.ofMinutes(20));
  }

  /** The same limits as a plain rule the domain can check. */
  public UploadPolicy toPolicy() {
    return new UploadPolicy(maxSizeBytes, allowedContentTypes);
  }
}
