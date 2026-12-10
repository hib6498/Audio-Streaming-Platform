package org.hib6498.audio_streaming.user;

/**
 * "A user was created or changed": the message auth_service sends on the {@code user} queue. A
 * contract, not an entity: see {@code contracts/events/README.md}. {@code schemaVersion} may be
 * missing (that means 1); a newer one is rejected.
 */
public record UserProfileChanged(
    Integer schemaVersion, Long userId, String username, String displayName) {
  public static final int SCHEMA_VERSION = 1;
}
