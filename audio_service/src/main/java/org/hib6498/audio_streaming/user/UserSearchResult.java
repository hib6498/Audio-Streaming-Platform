package org.hib6498.audio_streaming.user;

import org.hib6498.audio_streaming.api.ApiPaths;

/**
 * A user as the logged-in artist picker shows them. Kept apart from {@link UserRef} so that public
 * responses cannot start carrying usernames.
 */
public record UserSearchResult(Long userId, String displayName, String username, String avatarUrl) {

  static UserSearchResult from(UserInfoEntity user, ApiPaths paths) {
    return new UserSearchResult(
        user.getUserId(),
        user.getDisplayName(),
        user.getUsername(),
        paths.avatar(user.getUserId()));
  }
}
