package org.hib6498.auth_microservice.user;

import jakarta.persistence.*;
import java.sql.Timestamp;
import lombok.Getter;
import lombok.Setter;
import lombok.experimental.Accessors;
import org.hibernate.annotations.UpdateTimestamp;

@Entity
@Table(name = "profile")
@Getter
@Setter
@Accessors(chain = true)
public class Profile {
  @Id
  @Column(name = "user_id")
  private Long userId;

  @OneToOne(fetch = FetchType.LAZY)
  @MapsId
  @JoinColumn(name = "user_id")
  private User user;

  @Column(name = "description")
  private String description;

  /** Storage key of the avatar image in the assets bucket, or null for the default avatar. */
  @Column(name = "profile_pic")
  private String profilePic;

  @UpdateTimestamp
  @Column(name = "updated_at", nullable = false)
  private Timestamp updatedAt;
}
