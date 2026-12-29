package org.hib6498.audio_streaming.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.auth0.jwt.exceptions.JWTVerificationException;
import com.auth0.jwt.exceptions.TokenExpiredException;
import jakarta.servlet.Filter;
import jakarta.servlet.http.HttpServletRequest;
import java.util.concurrent.atomic.AtomicInteger;
import org.hib6498.audio_streaming.configs.SecurityConfig;
import org.hib6498.audio_streaming.exceptions.ApiExceptionHandler;
import org.hib6498.common.config.CorsConfig;
import org.hib6498.common.security.ApiSecurityErrorHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

/**
 * security is default-deny with the explicit public list, a rejected token ends the request, and
 * the errors are problem+json.
 *
 * <p>Loads the real SecurityConfig, JWTFilter, error handlers and CORS config in a small Spring
 * context with a stand-in controller and a mocked JWTUtils. No database, no Docker.
 */
@SpringJUnitWebConfig(SecurityRulesTest.TestConfig.class)
class SecurityRulesTest {

  @Configuration
  @EnableWebMvc
  @Import({
    SecurityConfig.class,
    JWTFilter.class,
    ApiSecurityErrorHandler.class,
    ApiExceptionHandler.class,
    CorsConfig.class
  })
  static class TestConfig {
    @Bean
    JWTUtils jwtUtils() {
      return mock(JWTUtils.class);
    }

    @Bean
    ProbeController probeController() {
      return new ProbeController();
    }
  }

  /** Answers 200 on every path and says who the caller is, and counts how often it is reached. */
  @RestController
  static class ProbeController {
    static final AtomicInteger CALLS = new AtomicInteger();

    @RequestMapping("/**")
    String any(@AuthenticationPrincipal AuthenticatedUser user) {
      CALLS.incrementAndGet();
      return user == null ? "anonymous" : "user-" + user.userId();
    }
  }

  @Autowired WebApplicationContext context;

  @Autowired
  @Qualifier("springSecurityFilterChain")
  Filter securityChain;

  @Autowired JWTUtils jwtUtils;

  MockMvc mvc;

  @BeforeEach
  void setUp() {
    ProbeController.CALLS.set(0);
    mvc = MockMvcBuilders.webAppContextSetup(context).addFilters(securityChain).build();

    reset(jwtUtils);
    when(jwtUtils.extractJwtFromRequest(any()))
        .thenAnswer(invocation -> {
          String header =
              ((HttpServletRequest) invocation.getArgument(0)).getHeader("Authorization");
          return header != null && header.startsWith("Bearer ") ? header.substring(7) : null;
        });
    when(jwtUtils.validateTokenAndRetrieveUser("good")).thenReturn(new AuthenticatedUser(7L));
    when(jwtUtils.validateTokenAndRetrieveUser("expired"))
        .thenThrow(mock(TokenExpiredException.class));
    when(jwtUtils.validateTokenAndRetrieveUser("bad"))
        .thenThrow(new JWTVerificationException("library-internal-message"));
    when(jwtUtils.validateTokenAndRetrieveUser("boom"))
        .thenThrow(new IllegalStateException("secret-internal-detail"));
  }

  // ---------- the public list ----------

  @ParameterizedTest
  @ValueSource(
      strings = {
        "/tracks",
        "/tracks/1",
        "/tracks/1/stream-url",
        "/tracks/1/artwork",
        "/artists",
        "/users/1/tracks",
        "/users/1/playlists",
        "/playlists",
        "/playlists/1",
        "/playlists/1/tracks",
        "/playlists/1/artwork"
      })
  void the_public_endpoints_work_without_a_token(String path) throws Exception {
    mvc.perform(get(path)).andExpect(status().isOk()).andExpect(content().string("anonymous"));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {"/actuator/health", "/actuator/health/liveness", "/actuator/health/readiness"})
  void the_health_status_is_open_on_the_application_port(String path) throws Exception {
    mvc.perform(get(path)).andExpect(status().isOk()).andExpect(content().string("anonymous"));
  }

  @Test
  void a_valid_user_token_is_no_key_to_the_metrics() throws Exception {
    mvc.perform(get("/actuator/prometheus").header("Authorization", "Bearer good"))
        .andExpect(status().isForbidden());
    assertThat(ProbeController.CALLS).hasValue(0);
  }

  // ---------- everything else is denied ----------

  @ParameterizedTest
  @CsvSource({
    "POST,/uploads",
    "GET,/uploads/1",
    "POST,/uploads/1/complete",
    "GET,/me/tracks",
    "PATCH,/tracks/1",
    "PUT,/tracks/1/artwork",
    "DELETE,/tracks/1",
    "POST,/tracks",
    "POST,/playlists",
    "PATCH,/playlists/1",
    "DELETE,/playlists/1",
    "PUT,/playlists/1/tracks/2",
    "DELETE,/playlists/1/tracks/2",
    "GET,/something-added-later",
    "GET,/track/all",
    "GET,/user/all",
    "GET,/playlist/all",
    "GET,/actuator/prometheus",
    "GET,/actuator/env"
  })
  void everything_not_on_the_public_list_needs_a_token(String method, String path)
      throws Exception {
    mvc.perform(request(HttpMethod.valueOf(method), path))
        .andExpect(status().isUnauthorized())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
        .andExpect(jsonPath("$.status").value(401))
        .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
        .andExpect(jsonPath("$.instance").value(path));

    assertThat(ProbeController.CALLS).hasValue(0);
  }

  // ---------- tokens ----------

  @Test
  void a_valid_token_authenticates_on_a_protected_endpoint() throws Exception {
    mvc.perform(get("/me/tracks").header("Authorization", "Bearer good"))
        .andExpect(status().isOk())
        .andExpect(content().string("user-7"));
  }

  @Test
  void a_valid_token_is_also_used_on_a_public_endpoint() throws Exception {
    mvc.perform(get("/tracks/1").header("Authorization", "Bearer good"))
        .andExpect(status().isOk())
        .andExpect(content().string("user-7"));
  }

  @Test
  void authenticating_does_not_create_a_session() throws Exception {
    MvcResult result =
        mvc.perform(get("/me/tracks").header("Authorization", "Bearer good"))
            .andExpect(status().isOk())
            .andReturn();

    assertThat(result.getRequest().getSession(false)).isNull();
  }

  @Test
  void an_expired_token_is_rejected_even_on_a_public_endpoint_and_the_request_stops()
      throws Exception {
    mvc.perform(get("/tracks").header("Authorization", "Bearer expired"))
        .andExpect(status().isUnauthorized())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
        .andExpect(jsonPath("$.code").value("TOKEN_EXPIRED"));

    assertThat(ProbeController.CALLS).hasValue(0);
  }

  @Test
  void a_bad_token_is_401_token_invalid_and_the_request_stops() throws Exception {
    mvc.perform(get("/me/tracks").header("Authorization", "Bearer bad"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("TOKEN_INVALID"))
        .andExpect(content().string(not(containsString("library-internal-message"))));

    assertThat(ProbeController.CALLS).hasValue(0);
  }

  @Test
  void an_unexpected_failure_while_checking_a_token_is_a_generic_500_and_the_request_stops()
      throws Exception {
    mvc.perform(get("/tracks").header("Authorization", "Bearer boom"))
        .andExpect(status().isInternalServerError())
        .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
        .andExpect(content().string(not(containsString("secret-internal-detail"))));

    assertThat(ProbeController.CALLS).hasValue(0);
  }

  // ---------- CORS ----------

  @Test
  void a_browser_preflight_for_patch_is_answered_without_a_token() throws Exception {
    mvc.perform(
            options("/playlists/1")
                .header("Origin", "http://localhost:5173")
                .header("Access-Control-Request-Method", "PATCH")
                .header("Access-Control-Request-Headers", "Authorization,Content-Type"))
        .andExpect(status().isOk())
        .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"))
        .andExpect(header().string("Access-Control-Allow-Methods", containsString("PATCH")));
  }

  @Test
  void the_location_header_is_readable_by_browsers() throws Exception {
    mvc.perform(get("/tracks").header("Origin", "http://localhost:5173"))
        .andExpect(status().isOk())
        .andExpect(header().string("Access-Control-Expose-Headers", containsString("Location")));
  }
}
