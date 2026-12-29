package org.hib6498.engagement.catalog;

/** Only the id matters here; the names in the message are ignored. */
public record UserProfileChanged(Integer schemaVersion, Long userId) {
  public static final int SCHEMA_VERSION = 1;
}
