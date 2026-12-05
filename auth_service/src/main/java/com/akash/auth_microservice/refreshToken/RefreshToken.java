package com.akash.auth_microservice.refreshToken;

import com.akash.auth_microservice.user.User;
import jakarta.persistence.*;
import java.sql.Timestamp;
import lombok.Getter;
import lombok.Setter;
import lombok.experimental.Accessors;

/** The database never sees the token itself, only its SHA-256 hash. */
@Table(name = "refresh_tokens")
@Entity
@Getter
@Setter
@Accessors(chain = true)
public class RefreshToken {

  @Id
  @Column(name = "token_hash", nullable = false, updatable = false)
  private String tokenHash;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "user_id", nullable = false, updatable = false)
  private User user;

  @Column(name = "expires_at", nullable = false, updatable = false)
  private Timestamp expiresAt;

  @Column(name = "revoked", nullable = false)
  private boolean revoked;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Timestamp createdAt;
}
