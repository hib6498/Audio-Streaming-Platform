package org.hib6498.auth_microservice.user;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Server-relative URLs of this service, built from the context path it is mounted under. */
@Component
public class UserPaths {
  private final String contextPath;

  public UserPaths(@Value("${server.servlet.context-path:}") String contextPath) {
    this.contextPath = contextPath;
  }

  public String avatar(Long userId) {
    return contextPath + "/users/" + userId + "/avatar";
  }
}
