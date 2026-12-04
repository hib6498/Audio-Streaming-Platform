package org.hib6498.audio_streaming.user;

import org.hib6498.audio_streaming.api.ApiPaths;

/** The only shape in which a user appears in a public response. */
public record UserRef(Long userId, String displayName, String avatarUrl) {

  public static UserRef from(UserInfoEntity user, ApiPaths paths) {
    return new UserRef(user.getUserId(), user.getDisplayName(), paths.avatar(user.getUserId()));
  }
}
