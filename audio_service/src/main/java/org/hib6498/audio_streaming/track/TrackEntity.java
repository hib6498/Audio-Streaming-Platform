package org.hib6498.audio_streaming.track;

import lombok.ToString;

import org.hib6498.audio_streaming.track.domain.TrackStatus;
import jakarta.persistence.*;
import java.sql.Timestamp;
import java.util.List;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.Accessors;
import org.hibernate.annotations.CreationTimestamp;

@Table(name = "tracks")
@Entity
@Data
@Accessors(chain = true)
@EqualsAndHashCode(of = "trackId")
// Not the artist rows: they point back at the track, and a log line must not load them.
@ToString(exclude = "features")
public class TrackEntity {
  @Id
  @SequenceGenerator(name = "tracks_seq", sequenceName = "tracks_track_id_seq", allocationSize = 50)
  @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "tracks_seq")
  @Column(name = "track_id", updatable = false)
  private Long trackId;

  @Column(name = "title", nullable = false)
  private String title;

  @Column(name = "status", nullable = false)
  @Enumerated(EnumType.STRING)
  private TrackStatus trackStatus;

  /** Storage key of the artwork image in the assets area, or null for the default image. */
  @Column(name = "cover_art_key")
  private String coverArtKey;

  @Column(name = "cover_art_content_type", length = 100)
  private String coverArtContentType;

  @CreationTimestamp
  @Column(name = "created_at", updatable = false, nullable = false)
  private Timestamp createdAt;

  @OneToMany(
      fetch = FetchType.LAZY,
      cascade = CascadeType.ALL,
      orphanRemoval = true,
      mappedBy = "track")
  private List<TrackUserEntity> features;

  /** Storage key of the playable audio in the tracks area. Set when the track becomes READY. */
  @Column(name = "stream_key")
  private String streamKey;

  @Column(name = "failure_reason", length = 1000)
  private String failureReason;
}
