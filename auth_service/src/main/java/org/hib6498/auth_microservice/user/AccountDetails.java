package org.hib6498.auth_microservice.user;

import java.util.Collection;
import java.util.List;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

/**
 * What Spring Security needs to check a login: the name, the password hash and the id. A copy made
 * for that one job, so the {@link User} entity is not a security class.
 */
public record AccountDetails(Long userId, String username, String passwordHash)
    implements UserDetails {

  @Override
  public Collection<? extends GrantedAuthority> getAuthorities() {
    return List.of();
  }

  @Override
  public String getPassword() {
    return passwordHash;
  }

  @Override
  public String getUsername() {
    return username;
  }

  @Override
  public String toString() {
    return "AccountDetails[userId=" + userId + "]"; // never the hash
  }
}
