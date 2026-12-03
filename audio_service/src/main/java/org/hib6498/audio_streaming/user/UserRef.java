package org.hib6498.audio_streaming.user;

/** The only shape in which a user appears in a public response. */
public record UserRef(Long userId, String displayName, String avatarUrl) {}
