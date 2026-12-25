package org.hib6498.auth_microservice.user;

/**
 * "A user was created": the message audio_service reads from the {@code user} queue. A contract,
 * not an entity: see {@code contracts/events/README.md}, and the golden example both services'
 * tests read. Adding an optional field keeps {@code schemaVersion}; changing or removing one raises
 * it.
 */
public record UserProfileChanged(
    Integer schemaVersion, Long userId, String username, String displayName) {
  public static final int SCHEMA_VERSION = 1;

  public static UserProfileChanged of(Long userId, String username, String displayName) {
    return new UserProfileChanged(SCHEMA_VERSION, userId, username, displayName);
  }
}
