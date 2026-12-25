package org.hib6498.auth_microservice.refreshToken;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Wakes up once a day; the work, and its transaction, belong to {@link RefreshTokenService}. */
@Component
public class ExpiredTokenCleanupSchedule {
  private final RefreshTokenService refreshTokens;

  public ExpiredTokenCleanupSchedule(RefreshTokenService refreshTokens) {
    this.refreshTokens = refreshTokens;
  }

  @Scheduled(cron = "@daily")
  public void deleteExpiredTokens() {
    refreshTokens.deleteUnusable();
  }
}
