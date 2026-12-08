package org.hib6498.audio_streaming.track;

/**
 * Published, inside the deleting transaction, when a track is deleted. Modules that keep their own
 * rows about a track (playlist entries, upload sessions) listen and remove them, so the catalog
 * does not have to know that those modules exist.
 */
public record TrackDeleted(Long trackId) {}
