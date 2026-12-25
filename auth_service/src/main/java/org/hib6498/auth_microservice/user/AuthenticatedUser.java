package org.hib6498.auth_microservice.user;

/**
 * Who is calling: the id taken from a verified access token, nothing more. This is the security
 * principal controllers receive. It is not the {@link User} entity, which holds the password hash.
 */
public record AuthenticatedUser(Long userId) {}
