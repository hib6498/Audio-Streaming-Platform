package org.hib6498.audio_streaming.upload;

import java.util.List;
import org.hib6498.audio_streaming.upload.domain.UploadPolicy;
import org.springframework.boot.context.properties.ConfigurationProperties;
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
        List<String> allowedContentTypes) {

  /** The same limits as a plain rule the domain can check. */
  public UploadPolicy toPolicy() {
    return new UploadPolicy(maxSizeBytes, allowedContentTypes);
  }
}
