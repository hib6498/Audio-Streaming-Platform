package com.akash.auth_microservice.user;

import jakarta.persistence.*;
import java.sql.Timestamp;
import java.util.Collection;
import java.util.List;
import lombok.Getter;
import lombok.Setter;
import lombok.experimental.Accessors;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

@Entity
@Table(name = "users")
@Getter
@Setter
@Accessors(chain = true)
public class User implements UserDetails {
  @Id
  @SequenceGenerator(name = "users_seq", sequenceName = "users_user_id_seq", allocationSize = 50)
  @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "users_seq")
  @Column(name = "user_id")
  private Long userId;

  @Column(name = "username", nullable = false, unique = true, updatable = false)
  private String username;

  /** Stored trimmed and lower-cased. */
  @Column(name = "email", nullable = false, unique = true, updatable = false)
  private String email;

  @Column(name = "display_name", nullable = false)
  private String displayName;

  @Column(name = "password", nullable = false)
  private String password;

  @CreationTimestamp
  @Column(name = "created_at", updatable = false, nullable = false)
  private Timestamp createdAt;

  @UpdateTimestamp
  @Column(name = "updated_at", nullable = false)
  private Timestamp updatedAt;

  @Override
  public Collection<? extends GrantedAuthority> getAuthorities() {
    return List.of();
  }
}
