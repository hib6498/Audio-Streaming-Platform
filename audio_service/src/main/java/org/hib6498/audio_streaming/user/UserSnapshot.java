package org.hib6498.audio_streaming.user;

/**
 * A user as auth_service's internal endpoints answer ({@code /internal/users/...}, API contract
 * section 6). Read-only shape: it is turned into a replica row by {@link UserService}.
 */
public record UserSnapshot(Long userId, String displayName, String username, String profilePic) {

  UserInfoEntity toEntity() {
    return new UserInfoEntity()
        .setUserId(userId)
        .setUsername(username)
        .setDisplayName(displayName)
        .setProfilePic(profilePic);
  }
}
