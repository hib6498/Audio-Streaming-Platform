package org.hib6498.audio_streaming.security;

/**
 * Who is calling: the id taken from a verified access token, nothing more. This is the security
 * principal that controllers receive. It is deliberately not the replica entity of the {@code
 * user} module, so no other module has to import that entity just to know the caller's id.
 */
public record AuthenticatedUser(Long userId) {}
