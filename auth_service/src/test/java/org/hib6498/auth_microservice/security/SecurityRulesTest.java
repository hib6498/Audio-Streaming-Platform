package org.hib6498.auth_microservice.security;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.auth0.jwt.exceptions.JWTVerificationException;
import com.auth0.jwt.exceptions.TokenExpiredException;
import jakarta.servlet.Filter;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Optional;
import org.hib6498.auth_microservice.audio_client.Service;
import org.hib6498.auth_microservice.audio_client.ServiceDetailsService;
import org.hib6498.auth_microservice.audio_client.ServiceRepository;
import org.hib6498.auth_microservice.exceptions.ApiExceptionHandler;
import org.hib6498.auth_microservice.user.AuthenticatedUser;
import org.hib6498.auth_microservice.user.UserService;
import org.hib6498.auth_microservice.utils.JWTUtils;
import org.hib6498.common.config.CorsConfig;
import org.hib6498.common.security.ApiSecurityErrorHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

/**
 * The real security configuration with the real filters, in front of one probe controller that
 * answers 200 and names who the caller is. Token checking is mocked: "good" is user 7, "svc" is the
 * audio service, "expired" is expired, anything else is invalid.
 */
@SpringJUnitWebConfig(SecurityRulesTest.TestConfig.class)
class SecurityRulesTest {

  @Configuration
  @EnableWebMvc
  @Import({
    SecurityConfig.class,
    UserJWTFilter.class,
    ServiceJWTFilter.class,
    ApiSecurityErrorHandler.class,
    ApiExceptionHandler.class,
    CorsConfig.class,
    Probe.class
  })
  static class TestConfig {
    @Bean
    JWTUtils jwtUtils() {
      JWTUtils utils = mock(JWTUtils.class);
      when(utils.extractAccessTokenFromRequest(any(HttpServletRequest.class)))
          .thenAnswer(call -> {
            String header = ((HttpServletRequest) call.getArgument(0)).getHeader("Authorization");
            return header != null && header.startsWith("Bearer ") ? header.substring(7) : null;
          });
      when(utils.validateTokenAndRetrieveId("good", JWTUtils.USER_SUBJECT)).thenReturn("7");
      when(utils.validateTokenAndRetrieveId("ghost", JWTUtils.USER_SUBJECT)).thenReturn("8");
      when(utils.validateTokenAndRetrieveId("weird", JWTUtils.USER_SUBJECT)).thenReturn("abc");
      when(utils.validateTokenAndRetrieveId("svc", JWTUtils.SERVICE_SUBJECT)).thenReturn("audio");
      when(utils.validateTokenAndRetrieveId(eq("expired"), any()))
          .thenThrow(new TokenExpiredException("expired", java.time.Instant.EPOCH));
      for (String wrongSubject : new String[] {"good", "ghost", "weird"}) {
        when(utils.validateTokenAndRetrieveId(wrongSubject, JWTUtils.SERVICE_SUBJECT))
            .thenThrow(new JWTVerificationException("wrong subject"));
      }
      when(utils.validateTokenAndRetrieveId("svc", JWTUtils.USER_SUBJECT))
          .thenThrow(new JWTVerificationException("wrong subject"));
      when(utils.validateTokenAndRetrieveId("garbage", JWTUtils.USER_SUBJECT))
          .thenThrow(new JWTVerificationException("bad"));
      when(utils.validateTokenAndRetrieveId("garbage", JWTUtils.SERVICE_SUBJECT))
          .thenThrow(new JWTVerificationException("bad"));
      return utils;
    }

    @Bean
    UserService userService() {
      UserService service = mock(UserService.class);
      when(service.exists(7L)).thenReturn(true);
      when(service.exists(8L)).thenReturn(false);
      return service;
    }

    @Bean
    ServiceDetailsService serviceDetailsService() {
      ServiceDetailsService service = mock(ServiceDetailsService.class);
      when(service.loadUserByUsername("audio"))
          .thenReturn(new Service().setClientId("audio").setSecret("x"));
      return service;
    }

    @Bean
    ServiceRepository serviceRepository() {
      ServiceRepository repo = mock(ServiceRepository.class);
      when(repo.findByClientId("audio"))
          .thenReturn(Optional.of(new Service().setClientId("audio").setSecret("x")));
      return repo;
    }
  }

  @RestController
  static class Probe {
    @RequestMapping("/**")
    String whoAmI() {
      Authentication auth = SecurityContextHolder.getContext().getAuthentication();
      if (auth != null && auth.getPrincipal() instanceof AuthenticatedUser user)
        return "user-" + user.userId();
      if (auth != null && auth.getPrincipal() instanceof Service svc)
        return "service-" + svc.getClientId();
      return "anonymous";
    }
  }

  @Autowired WebApplicationContext context;

  @Autowired
  @Qualifier("springSecurityFilterChain")
  Filter securityChain;

  MockMvc mvc;

  @BeforeEach
  void setUp() {
    mvc = MockMvcBuilders.webAppContextSetup(context).addFilters(securityChain).build();
  }

  private static String bearer(String token) {
    return "Bearer " + token;
  }

  // ---------------------------------------------------------------- public endpoints

  @Test
  void the_public_user_pages_work_without_a_token() throws Exception {
    mvc.perform(get("/users/9"))
        .andExpect(status().isOk())
        .andExpect(content().string("anonymous"));
    mvc.perform(get("/users/9/avatar")).andExpect(status().isOk());
  }

  @Test
  void the_auth_endpoints_work_without_a_token() throws Exception {
    for (String path :
        new String[] {"/auth/register", "/auth/login", "/auth/refresh", "/auth/logout"}) {
      mvc.perform(post(path)).andExpect(status().isOk()).andExpect(content().string("anonymous"));
    }
  }

  @Test
  void the_auth_endpoints_ignore_an_expired_or_invalid_token() throws Exception {
    // Refreshing happens exactly when the access token has expired; logging out must never fail.
    for (String token : new String[] {"expired", "garbage"}) {
      mvc.perform(post("/auth/refresh").header("Authorization", bearer(token)))
          .andExpect(status().isOk())
          .andExpect(content().string("anonymous"));
      mvc.perform(post("/auth/logout").header("Authorization", bearer(token)))
          .andExpect(status().isOk());
    }
  }

  // ---------------------------------------------------------------- /users/me is private

  @Test
  void me_needs_a_login_even_though_other_users_are_public() throws Exception {
    mvc.perform(get("/users/me"))
        .andExpect(status().isUnauthorized())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
        .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    mvc.perform(patch("/users/me")).andExpect(status().isUnauthorized());
    mvc.perform(put("/users/me/avatar")).andExpect(status().isUnauthorized());
  }

  @Test
  void a_valid_token_identifies_the_user() throws Exception {
    mvc.perform(get("/users/me").header("Authorization", bearer("good")))
        .andExpect(status().isOk())
        .andExpect(content().string("user-7"));
    mvc.perform(get("/users/9").header("Authorization", bearer("good")))
        .andExpect(content().string("user-7"));
  }

  // ---------------------------------------------------------------- bad tokens are always rejected

  @Test
  void an_expired_token_is_401_token_expired_on_public_and_private_endpoints() throws Exception {
    mvc.perform(get("/users/9").header("Authorization", bearer("expired")))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("TOKEN_EXPIRED"));
    mvc.perform(get("/users/me").header("Authorization", bearer("expired")))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("TOKEN_EXPIRED"));
  }

  @Test
  void a_token_that_is_wrong_in_any_way_is_401_token_invalid() throws Exception {
    for (String token : new String[] {"garbage", "weird", "ghost", "svc"}) {
      mvc.perform(get("/users/9").header("Authorization", bearer(token)))
          .andExpect(status().isUnauthorized())
          .andExpect(jsonPath("$.code").value("TOKEN_INVALID"));
    }
  }

  // ---------------------------------------------------------------- everything else is denied

  @Test
  void anything_not_on_the_public_list_needs_a_login() throws Exception {
    mvc.perform(get("/hello")).andExpect(status().isUnauthorized());
    mvc.perform(get("/auth/login")).andExpect(status().isUnauthorized());
    mvc.perform(post("/users/9")).andExpect(status().isUnauthorized());
    mvc.perform(get("/users")).andExpect(status().isUnauthorized());
    mvc.perform(get("/something/new")).andExpect(status().isUnauthorized());
  }

  @Test
  void the_old_paths_are_gone() throws Exception {
    mvc.perform(post("/user/login")).andExpect(status().isUnauthorized());
    mvc.perform(post("/user/register")).andExpect(status().isUnauthorized());
    mvc.perform(get("/user/me")).andExpect(status().isUnauthorized());
    mvc.perform(post("/service/login")).andExpect(status().isUnauthorized());
    mvc.perform(get("/service/user/1")).andExpect(status().isUnauthorized());
  }

  // ---------------------------------------------------------------- /internal

  @Test
  void the_service_login_is_open_and_the_rest_of_internal_needs_a_service_token() throws Exception {
    mvc.perform(post("/internal/service/login")).andExpect(status().isOk());
    mvc.perform(get("/internal/users/7"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    mvc.perform(post("/internal/users/lookup")).andExpect(status().isUnauthorized());
    mvc.perform(get("/internal/users")).andExpect(status().isUnauthorized());
  }

  @Test
  void a_service_token_opens_internal() throws Exception {
    mvc.perform(get("/internal/users/7").header("Authorization", bearer("svc")))
        .andExpect(status().isOk())
        .andExpect(content().string("service-audio"));
    mvc.perform(get("/internal/users").header("Authorization", bearer("svc")))
        .andExpect(status().isOk())
        .andExpect(content().string("service-audio"));
  }

  @Test
  void a_user_token_does_not_open_internal_and_a_service_token_does_not_open_user_endpoints()
      throws Exception {
    mvc.perform(get("/internal/users/7").header("Authorization", bearer("good")))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("TOKEN_INVALID"));
    mvc.perform(get("/users/me").header("Authorization", bearer("svc")))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("TOKEN_INVALID"));
  }

  @Test
  void an_expired_service_token_is_401_token_expired() throws Exception {
    mvc.perform(get("/internal/users/7").header("Authorization", bearer("expired")))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("TOKEN_EXPIRED"));
  }

  // ---------------------------------------------------------------- CORS

  @Test
  void a_preflight_for_patch_from_the_front_end_is_allowed_and_location_is_exposed()
      throws Exception {
    mvc.perform(
            options("/users/me")
                .header("Origin", "http://localhost:5173")
                .header("Access-Control-Request-Method", "PATCH")
                .header("Access-Control-Request-Headers", "Authorization"))
        .andExpect(status().isOk())
        .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"))
        .andExpect(header().string("Access-Control-Allow-Credentials", "true"));
    mvc.perform(get("/users/9").header("Origin", "http://localhost:5173"))
        .andExpect(header().string("Access-Control-Expose-Headers", "Location, Retry-After"));
  }

  // ---------- operational endpoints ----------

  @Test
  void the_health_status_is_open_on_the_application_port() throws Exception {
    mvc.perform(get("/actuator/health")).andExpect(status().isOk());
    mvc.perform(get("/actuator/health/readiness")).andExpect(status().isOk());
  }

  @Test
  void the_metrics_are_closed_on_the_application_port() throws Exception {
    mvc.perform(get("/actuator/prometheus")).andExpect(status().isUnauthorized());
    mvc.perform(get("/actuator/env")).andExpect(status().isUnauthorized());
  }
}
