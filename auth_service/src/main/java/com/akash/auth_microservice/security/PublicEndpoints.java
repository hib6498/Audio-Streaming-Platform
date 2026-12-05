package com.akash.auth_microservice.security;

import java.util.List;

/** The endpoints that work without a login (API contract, section 2). */
public final class PublicEndpoints {
  private PublicEndpoints() {}

  /** These never look at the Authorization header: refreshing happens when it has expired. */
  public static final String AUTH_PREFIX = "/auth/";

  private static final List<String> POST_PATTERNS =
      List.of("/auth/register", "/auth/login", "/auth/refresh", "/auth/logout");

  private static final List<String> GET_PATTERNS = List.of("/users/*", "/users/*/avatar");

  public static String[] postPatterns() {
    return POST_PATTERNS.toArray(String[]::new);
  }

  public static String[] getPatterns() {
    return GET_PATTERNS.toArray(String[]::new);
  }
}
