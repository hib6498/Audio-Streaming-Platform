package org.hib6498.audio_streaming.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.web.util.matcher.RequestMatcher;

/** Who may reach /actuator, for both ways of running it (D-090). Needs no Spring context. */
class ManagementAccessTest {

  private final MockEnvironment samePort = new MockEnvironment().withProperty("server.port", "8090");
  private final MockEnvironment ownPort =
      new MockEnvironment()
          .withProperty("server.port", "8090")
          .withProperty("management.server.port", "8091");

  private static MockHttpServletRequest request(String path) {
    MockHttpServletRequest request = new MockHttpServletRequest("GET", path);
    request.setServletPath(path);
    return request;
  }

  private static boolean anyMatches(RequestMatcher[] matchers, String path) {
    return Arrays.stream(matchers).anyMatch(matcher -> matcher.matches(request(path)));
  }

  @Test
  void on_the_application_port_only_the_health_status_is_open() {
    RequestMatcher[] open = ManagementAccess.open(samePort);

    assertThat(anyMatches(open, "/actuator/health")).isTrue();
    assertThat(anyMatches(open, "/actuator/health/readiness")).isTrue();
    assertThat(anyMatches(open, "/actuator/prometheus")).isFalse();
    assertThat(anyMatches(open, "/actuator/env")).isFalse();
  }

  @Test
  void on_the_application_port_everything_else_under_actuator_is_closed() {
    RequestMatcher[] closed = ManagementAccess.closed();

    assertThat(anyMatches(closed, "/actuator/prometheus")).isTrue();
    assertThat(anyMatches(closed, "/actuator/env")).isTrue();
  }

  @Test
  void on_a_management_port_of_its_own_every_endpoint_is_open() {
    RequestMatcher[] open = ManagementAccess.open(ownPort);

    assertThat(anyMatches(open, "/actuator/prometheus")).isTrue();
    assertThat(anyMatches(open, "/actuator/health/liveness")).isTrue();
  }

  @Test
  void the_API_paths_are_never_touched() {
    assertThat(anyMatches(ManagementAccess.open(ownPort), "/tracks")).isFalse();
    assertThat(anyMatches(ManagementAccess.closed(), "/tracks")).isFalse();
  }
}
