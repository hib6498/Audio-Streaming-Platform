package org.hib6498.audio_streaming.track.dtos;

import java.util.List;

/**
 * A field that is absent must be left alone, while one that is present as null is an error. A
 * record cannot tell those apart, but a setter is only called for fields that are actually in the
 * JSON.
 */
public class PatchTrackRequest {
  private boolean titleSet;
  private String title;
  private boolean featuredArtistIdsSet;
  private List<Long> featuredArtistIds;

  public void setTitle(String title) {
    this.title = title;
    this.titleSet = true;
  }

  public void setFeaturedArtistIds(List<Long> featuredArtistIds) {
    this.featuredArtistIds = featuredArtistIds;
    this.featuredArtistIdsSet = true;
  }

  public boolean hasTitle() {
    return titleSet;
  }

  public String title() {
    return title;
  }

  public boolean hasFeaturedArtistIds() {
    return featuredArtistIdsSet;
  }

  public List<Long> featuredArtistIds() {
    return featuredArtistIds;
  }
}
