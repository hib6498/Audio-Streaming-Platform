package org.hib6498.auth_microservice.audio_client;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.LongStream;
import org.hib6498.auth_microservice.config.JacksonConfig;
import org.hib6498.auth_microservice.exceptions.ApiException;
import org.hib6498.auth_microservice.exceptions.ApiExceptionHandler;
import org.hib6498.auth_microservice.exceptions.ErrorCode;
import org.hib6498.auth_microservice.exceptions.TooManyRequestsException;
import org.hib6498.auth_microservice.user.UserAccount;
import org.hib6498.auth_microservice.user.UserLookupResult;
import org.hib6498.auth_microservice.user.UserPage;
import org.hib6498.auth_microservice.user.UserService;
import org.hib6498.auth_microservice.utils.JWTUtils.AccessToken;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** The service-to-service endpoints. That they need a service token is SecurityRulesTest. */
class InternalControllerTest {

  private final ServiceAuthService serviceAuthService = mock(ServiceAuthService.class);
  private final UserService userService = mock(UserService.class);

  private MockMvc mvc;

  @BeforeEach
  void setUp() {
    Jackson2ObjectMapperBuilder builder = Jackson2ObjectMapperBuilder.json();
    new JacksonConfig().apiJsonCustomizer().customize(builder);
    ObjectMapper mapper = builder.build();
    mvc =
        MockMvcBuilders.standaloneSetup(new InternalController(serviceAuthService, userService))
            .setControllerAdvice(new ApiExceptionHandler())
            .setMessageConverters(new MappingJackson2HttpMessageConverter(mapper))
            .build();
  }

  private static UserAccount user(long id, String name) {
    return new UserAccount(id, "u" + id, "u" + id + "@example.com", name);
  }

  @Test
  void a_service_logs_in_and_gets_a_token_with_its_expiry() throws Exception {
    when(serviceAuthService.login("audio", "secret", "127.0.0.1"))
        .thenReturn(new AccessToken("service-jwt", Instant.parse("2026-12-01T10:15:00Z")));

    mvc.perform(
            post("/internal/service/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"id\":\"audio\",\"secret\":\"secret\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.accessToken").value("service-jwt"))
        .andExpect(jsonPath("$.expiresAt").value("2026-12-01T10:15:00Z"));
  }

  @Test
  void wrong_service_credentials_are_401() throws Exception {
    when(serviceAuthService.login(any(), any(), any()))
        .thenThrow(new BadCredentialsException("no"));

    mvc.perform(
            post("/internal/service/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"id\":\"audio\",\"secret\":\"wrong\"}"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
  }

  @Test
  void one_user_has_the_fields_audio_service_stores_and_no_profile_picture_path() throws Exception {
    when(userService.loadUserById(7L)).thenReturn(user(7L, "Ada"));

    mvc.perform(get("/internal/users/7"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.userId").value(7))
        .andExpect(jsonPath("$.displayName").value("Ada"))
        .andExpect(jsonPath("$.username").value("u7"))
        .andExpect(jsonPath("$.profilePic").value(""))
        .andExpect(jsonPath("$.email").doesNotExist());
  }

  @Test
  void an_unknown_user_is_404_user_not_found() throws Exception {
    when(userService.loadUserById(7L))
        .thenThrow(new ApiException(ErrorCode.USER_NOT_FOUND, "missing"));

    mvc.perform(get("/internal/users/7"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("USER_NOT_FOUND"));
  }

  @Test
  void a_lookup_returns_the_users_found_and_the_ids_that_were_not() throws Exception {
    when(userService.loadUsersByIds(List.of(7L, 8L)))
        .thenReturn(new UserLookupResult(List.of(user(7L, "Ada")), List.of(8L)));

    mvc.perform(
            post("/internal/users/lookup")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"ids\":[7,8]}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.users[0].userId").value(7))
        .andExpect(jsonPath("$.users[0].displayName").value("Ada"))
        .andExpect(jsonPath("$.remaining[0]").value(8));
  }

  @Test
  void a_lookup_with_no_ids_null_ids_or_too_many_ids_is_422() throws Exception {
    String tooMany =
        LongStream.rangeClosed(1, 101).mapToObj(Long::toString).collect(Collectors.joining(","));
    for (String body :
        List.of("{}", "{\"ids\":[]}", "{\"ids\":[1,null]}", "{\"ids\":[" + tooMany + "]}")) {
      mvc.perform(
              post("/internal/users/lookup").contentType(MediaType.APPLICATION_JSON).content(body))
          .andExpect(status().isUnprocessableEntity())
          .andExpect(jsonPath("$.errors[0].field").value("ids"));
    }
    verifyNoInteractions(userService);
  }

  @Test
  void the_user_list_is_a_page_that_says_where_the_next_one_starts() throws Exception {
    when(userService.loadUsersPage(6L, 2))
        .thenReturn(new UserPage(List.of(user(7L, "Ada"), user(9L, "Bo")), 9L));

    mvc.perform(get("/internal/users").param("afterId", "6").param("limit", "2"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.users.length()").value(2))
        .andExpect(jsonPath("$.users[0].userId").value(7))
        .andExpect(jsonPath("$.users[0].username").value("u7"))
        .andExpect(jsonPath("$.users[0].displayName").value("Ada"))
        .andExpect(jsonPath("$.users[0].profilePic").value(""))
        .andExpect(jsonPath("$.users[0].email").doesNotExist())
        .andExpect(jsonPath("$.nextAfterId").value(9));
  }

  @Test
  void the_last_page_has_a_null_next_and_the_defaults_are_from_the_start_100_at_a_time()
      throws Exception {
    when(userService.loadUsersPage(0L, 100))
        .thenReturn(new UserPage(List.of(user(7L, "Ada")), null));

    mvc.perform(get("/internal/users"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.users.length()").value(1))
        .andExpect(jsonPath("$.nextAfterId").value((Object) null));
  }

  @Test
  void a_user_list_with_a_negative_start_or_a_bad_limit_is_422() throws Exception {
    mvc.perform(get("/internal/users").param("afterId", "-1"))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.errors[0].field").value("afterId"));
    for (String limit : List.of("0", "-5", "101")) {
      mvc.perform(get("/internal/users").param("limit", limit))
          .andExpect(status().isUnprocessableEntity())
          .andExpect(jsonPath("$.errors[0].field").value("limit"));
    }
    verifyNoInteractions(userService);
  }

  @Test
  void a_service_that_has_failed_too_often_gets_429_and_a_retry_time() throws Exception {
    when(serviceAuthService.login(any(), any(), any()))
        .thenThrow(new TooManyRequestsException("slow down", java.time.Duration.ofSeconds(90)));

    mvc.perform(
            post("/internal/service/login")
                .contentType("application/json")
                .content("{\"id\":\"audio\",\"secret\":\"x\"}"))
        .andExpect(status().isTooManyRequests())
        .andExpect(header().string("Retry-After", "90"))
        .andExpect(jsonPath("$.code").value("TOO_MANY_REQUESTS"));
  }
}
