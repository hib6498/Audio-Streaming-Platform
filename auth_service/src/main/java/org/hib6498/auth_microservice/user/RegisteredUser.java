package org.hib6498.auth_microservice.user;

import java.time.Instant;

/** The result of a registration. */
public record RegisteredUser(Long userId, String username, String displayName, Instant createdAt) {}
