package org.hib6498.audio_streaming.security;

import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.actuate.autoconfigure.web.server.ManagementPortType;
import org.springframework.core.env.Environment;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

/**
 * Who may reach the operational endpoints ({@code /actuator/...}), decided in one place (D-090).
 *
 * <p>With a separate management port ({@code management.server.port}) the endpoints exist only on
 * that port, which belongs to the platform (probes, Prometheus) and is not published to users, so
 * they need no token. With the management endpoints on the application's own port, the only thing
 * open to everyone is the health status; metrics and everything else are refused, even for a
 * logged-in user, because a user token must never be a key to the metrics.
 *
 * <p>Plain path matchers, not {@code EndpointRequest}: that one needs the actuator beans of the
 * running application and fails in the small contexts the security tests use.
 */
public final class ManagementAccess {
  private static final String BASE = "/actuator";

  private ManagementAccess() {}

  /** Requests that need no login. Put these first. */
  public static RequestMatcher[] open(Environment environment) {
    List<RequestMatcher> open = new ArrayList<>();
    open.add(PathPatternRequestMatcher.withDefaults().matcher(BASE + "/health"));
    open.add(PathPatternRequestMatcher.withDefaults().matcher(BASE + "/health/**"));
    if (ManagementPortType.get(environment) == ManagementPortType.DIFFERENT) {
      open.add(PathPatternRequestMatcher.withDefaults().matcher(BASE + "/**"));
    }
    return open.toArray(RequestMatcher[]::new);
  }

  /** Requests that nobody may make on the application port. Put these right after {@code open}. */
  public static RequestMatcher[] closed() {
    return new RequestMatcher[] {PathPatternRequestMatcher.withDefaults().matcher(BASE + "/**")};
  }
}
