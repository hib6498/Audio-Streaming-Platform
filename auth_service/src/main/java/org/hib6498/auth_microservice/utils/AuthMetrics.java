package org.hib6498.auth_microservice.utils;

import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

/**
 * What an operator watches about signing in: a burst of failed logins is someone guessing, and a
 * burst of failed refreshes is a client holding tokens that no longer work.
 *
 * <ul>
 *   <li>{@code auth.logins{kind=user|service, outcome=success|failure}}
 *   <li>{@code auth.refreshes{outcome=success|failure}}
 *   <li>{@code auth.service.login.throttled}: service logins refused because of too many failures
 * </ul>
 */
@Component
public class AuthMetrics {
  private final MeterRegistry registry;

  public AuthMetrics(MeterRegistry registry) {
    this.registry = registry;
  }

  public void userLogin(boolean succeeded) {
    login("user", succeeded);
  }

  public void serviceLogin(boolean succeeded) {
    login("service", succeeded);
  }

  public void refresh(boolean succeeded) {
    registry.counter("auth.refreshes", "outcome", outcome(succeeded)).increment();
  }

  public void serviceLoginThrottled() {
    registry.counter("auth.service.login.throttled").increment();
  }

  private void login(String kind, boolean succeeded) {
    registry.counter("auth.logins", "kind", kind, "outcome", outcome(succeeded)).increment();
  }

  private static String outcome(boolean succeeded) {
    return succeeded ? "success" : "failure";
  }
}
