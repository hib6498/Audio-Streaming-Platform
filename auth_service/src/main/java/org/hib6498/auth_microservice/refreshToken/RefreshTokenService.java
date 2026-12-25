package org.hib6498.auth_microservice.refreshToken;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import org.hib6498.auth_microservice.exceptions.ApiException;
import org.hib6498.auth_microservice.exceptions.ErrorCode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Refresh tokens are random, opaque and single-use: every refresh uses the old one up and issues a
 * new one. Only the hash is stored.
 */
@Service
public class RefreshTokenService {
  private static final int TOKEN_BYTES = 32;

  /** The token as the client must hold it, and when the cookie should stop. */
  public record IssuedRefreshToken(String token, Instant expiresAt) {}

  private final RefreshTokenRepository repository;
  private final Clock clock;
  private final Duration lifetime;
  private final SecureRandom random = new SecureRandom();

  public RefreshTokenService(
      RefreshTokenRepository repository,
      Clock clock,
      @Value("${REFRESH_TOKEN_EXPIRATION}") int refreshTokenExpirationInDays) {
    this.repository = repository;
    this.clock = clock;
    this.lifetime = Duration.ofDays(refreshTokenExpirationInDays);
  }

  @Transactional
  public IssuedRefreshToken issue(Long userId) {
    byte[] bytes = new byte[TOKEN_BYTES];
    random.nextBytes(bytes);
    String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);

    Instant now = clock.instant();
    Instant expiresAt = now.plus(lifetime);
    repository.save(
        new RefreshToken()
            .setTokenHash(hash(token))
            .setUserId(userId)
            .setExpiresAt(Timestamp.from(expiresAt))
            .setCreatedAt(Timestamp.from(now))
            .setRevoked(false));
    return new IssuedRefreshToken(token, expiresAt);
  }

  /**
   * Uses the token up and issues its replacement. A token that is missing, unknown, expired or
   * already used is the same answer: REFRESH_TOKEN_INVALID.
   */
  @Transactional
  public Rotation rotate(String token) {
    if (token == null || token.isBlank()) throw invalid();

    String hash = hash(token);
    RefreshToken saved = repository.findById(hash).orElseThrow(RefreshTokenService::invalid);
    if (repository.consume(hash, Timestamp.from(clock.instant())) == 0) throw invalid();

    Long userId = saved.getUserId();
    return new Rotation(userId, issue(userId));
  }

  /** Logging out: forget the token. A token that is not there is not an error. */
  @Transactional
  public void revoke(String token) {
    if (token == null || token.isBlank()) return;
    repository.findById(hash(token)).ifPresent(repository::delete);
  }

  /** Expired and used-up tokens are of no use to anyone. */
  @Transactional
  public void deleteUnusable() {
    repository.deleteUnusable(Timestamp.from(clock.instant()));
  }

  /** The user a rotation was for, and the token that replaces the one just used. */
  public record Rotation(Long userId, IssuedRefreshToken token) {}

  static String hash(String token) {
    try {
      byte[] digest =
          MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(digest);
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("SHA-256 is always available", e);
    }
  }

  private static ApiException invalid() {
    return new ApiException(
        ErrorCode.REFRESH_TOKEN_INVALID, ErrorCode.REFRESH_TOKEN_INVALID.defaultDetail());
  }
}
