package org.hib6498.audio_streaming.user;

import lombok.ToString;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Data;
import lombok.experimental.Accessors;

/**
 * audio_service's own copy of the users it has seen. It is private to the {@code user} module:
 * other modules refer to a user by id and ask {@link UserService} for a {@link UserRef}. It is not
 * a message or an HTTP shape: those are {@link UserProfileChanged} and {@link UserSnapshot}.
 */
@Data
@Entity
@Table(name = "user_info_replica")
@Accessors(chain = true)
// A user is personal data: a log line shows the id, not the name.
@ToString(onlyExplicitlyIncluded = true)
public class UserInfoEntity {
  @Id
  @ToString.Include
  @Column(name = "user_id", updatable = false)
  private Long userId;

  @Column(name = "username", updatable = false)
  private String username;

  @Column(name = "display_name", nullable = false)
  private String displayName;

  @Column(name = "profile_pic")
  private String profilePic;
}
