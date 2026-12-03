package org.hib6498.audio_streaming.store;

import java.net.URL;
import java.time.Instant;

public record SignedUrl(URL url, Instant expiresAt) {}
