package org.hib6498.audio_streaming.playlist.dtos;

/** Checked by {@code PlaylistService}, which reports every problem at once as a 422. */
public record CreatePlaylistRequest(String title, String description) {}
