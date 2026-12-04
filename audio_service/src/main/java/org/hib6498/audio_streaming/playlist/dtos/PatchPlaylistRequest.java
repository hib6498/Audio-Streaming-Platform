package org.hib6498.audio_streaming.playlist.dtos;

/**
 * A field that is absent must be left alone, while one that is present as null means something
 * (clear the description) or is an error (the title). A record cannot tell those apart, but a
 * setter is only called for fields that are actually in the JSON.
 */
public class PatchPlaylistRequest {
  private boolean titleSet;
  private String title;
  private boolean descriptionSet;
  private String description;

  public void setTitle(String title) {
    this.title = title;
    this.titleSet = true;
  }

  public void setDescription(String description) {
    this.description = description;
    this.descriptionSet = true;
  }

  public boolean hasTitle() {
    return titleSet;
  }

  public String title() {
    return title;
  }

  public boolean hasDescription() {
    return descriptionSet;
  }

  public String description() {
    return description;
  }
}
