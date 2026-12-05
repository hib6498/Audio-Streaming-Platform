package com.akash.auth_microservice.refreshToken;

import java.sql.Timestamp;
import java.time.Clock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class ExpiredTokenCleanupSchedule {
  private final RefreshTokenRepository refreshTokenRepository;
  private final Clock clock;

  public ExpiredTokenCleanupSchedule(RefreshTokenRepository repository, Clock clock) {
    this.refreshTokenRepository = repository;
    this.clock = clock;
  }

  /** Expired and used-up tokens are of no use to anyone. */
  @Scheduled(cron = "@daily")
  @Transactional
  public void deleteExpiredTokens() {
    refreshTokenRepository.deleteUnusable(Timestamp.from(clock.instant()));
  }
}
