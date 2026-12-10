package org.hib6498.audio_streaming.track;

import lombok.ToString;

import jakarta.persistence.*;
import lombok.Data;
import lombok.experimental.Accessors;

/**
 * One artist of a track. The user is held as an id (inside the key): the user module owns user
 * rows, and the database keeps the foreign key.
 */
@Entity
@Data
@Table(name = "track_artists")
@Accessors(chain = true)
// Not the track: it lists its artist rows, which would list the track again.
@ToString(exclude = "track")
public class TrackUserEntity {
  @EmbeddedId private TrackUserKey key;

  @ManyToOne(fetch = FetchType.EAGER)
  @MapsId(value = "trackId")
  @JoinColumn(name = "track_id")
  private TrackEntity track;

  @Enumerated(EnumType.STRING)
  @Column(name = "role", nullable = false)
  private TrackRole role;

  public static TrackUserEntity of(TrackEntity track, Long userId, TrackRole role) {
    return new TrackUserEntity()
        .setKey(new TrackUserKey().setTrackId(track.getTrackId()).setUserId(userId))
        .setTrack(track)
        .setRole(role);
  }

  public Long userId() {
    return key.getUserId();
  }
}
