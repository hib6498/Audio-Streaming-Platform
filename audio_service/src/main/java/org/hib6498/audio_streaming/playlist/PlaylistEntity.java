package org.hib6498.audio_streaming.playlist;

import jakarta.persistence.*;
import java.sql.Timestamp;
import lombok.Data;
import lombok.experimental.Accessors;
import org.hib6498.audio_streaming.user.UserInfoEntity;
import org.hibernate.annotations.CreationTimestamp;

/**
 * A playlist's tracks are deliberately not mapped here: they are read a page at a time through
 * {@link PlaylistTrackRepository}, so loading a playlist can never pull in all of its entries.
 */
@Table(name = "playlist")
@Entity
@Data
@Accessors(chain = true)
public class PlaylistEntity {
  @Id
  @SequenceGenerator(
      name = "playlist_seq",
      sequenceName = "playlist_playlist_id_seq",
      allocationSize = 50)
  @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "playlist_seq")
  @Column(name = "playlist_id", updatable = false)
  private Long playlistId;

  @Column(name = "title", nullable = false)
  private String title;

  @CreationTimestamp
  @Column(name = "created_at", nullable = false, updatable = false)
  private Timestamp createdAt;

  @ManyToOne(fetch = FetchType.EAGER)
  @JoinColumn(name = "user_id")
  private UserInfoEntity userInfo;

  @Column(name = "description")
  private String description;

  @Column(name = "cover_art")
  private String coverArt;
}
