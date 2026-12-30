package org.hib6498.engagement.stats;

/** {@code liked} is about the caller, and false for someone who is not logged in. */
public record TrackStats(long trackId, long likeCount, long playCount, boolean liked) {}
