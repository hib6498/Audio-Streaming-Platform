package org.hib6498.auth_microservice.user;

/** What other classes may know about a user: the public fields and the email, never the hash. */
public record UserAccount(Long userId, String username, String email, String displayName) {

  static UserAccount of(User user) {
    return new UserAccount(
        user.getUserId(), user.getUsername(), user.getEmail(), user.getDisplayName());
  }
}
