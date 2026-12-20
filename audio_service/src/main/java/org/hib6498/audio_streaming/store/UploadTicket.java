package org.hib6498.audio_streaming.store;

import java.net.URL;
import java.time.Instant;
import java.util.Map;

/**
 * Send the file with an HTTP PUT to {@code url}, with exactly these headers, before {@code
 * expiresAt}.
 */
public record UploadTicket(URL url, Map<String, String> headers, Instant expiresAt) {
  public UploadTicket {
    headers = Map.copyOf(headers);
  }
}
