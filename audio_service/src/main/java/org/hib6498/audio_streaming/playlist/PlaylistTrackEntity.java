package org.hib6498.audio_streaming.playlist;

import lombok.ToString;

import jakarta.persistence.*;
import java.sql.Timestamp;
import lombok.Data;
import lombok.experimental.Accessors;

/** One entry of a playlist. The track is held as an id (inside the key), not as an entity. */
@Entity
@Table(name = "playlist_track")
@Data
@Accessors(chain = true)
@ToString(exclude = "playlist")
public class PlaylistTrackEntity {
  @EmbeddedId private PlaylistTrackKey key;

  @ManyToOne(fetch = FetchType.LAZY)
  @MapsId(value = "playlistId")
  @JoinColumn(name = "playlist_id")
  private PlaylistEntity playlist;

  /** Sets the order of a playlist. Written by {@link PlaylistTrackRepository#addIfAbsent}. */
  @Column(name = "added_at", nullable = false, updatable = false)
  private Timestamp addedAt;
}
