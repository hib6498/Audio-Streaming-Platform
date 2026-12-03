package org.hib6498.audio_streaming.track;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** What track artwork may be. Defaults apply when nothing is configured. */
@ConfigurationProperties(prefix = "uploads.artwork")
public record ArtworkLimits(
    @DefaultValue("5242880") long maxSizeBytes,
    @DefaultValue({"image/jpeg", "image/png", "image/webp"}) List<String> allowedContentTypes) {}
