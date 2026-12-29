package org.hib6498.engagement.likes;

/** {@code liked} is about the caller, and false for someone who is not logged in. */
public record TrackStats(long trackId, long likeCount, boolean liked) {}
