package com.akash.auth_microservice.audio_client;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.akash.auth_microservice.config.JacksonConfig;
import com.akash.auth_microservice.exceptions.ApiException;
import com.akash.auth_microservice.exceptions.ApiExceptionHandler;
import com.akash.auth_microservice.exceptions.ErrorCode;
import com.akash.auth_microservice.user.UserAccount;
import com.akash.auth_microservice.user.UserLookupResult;
import com.akash.auth_microservice.user.UserService;
import com.akash.auth_microservice.utils.JWTUtils.AccessToken;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.LongStream;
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
    when(serviceAuthService.login("audio", "secret"))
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
    when(serviceAuthService.login(any(), any())).thenThrow(new BadCredentialsException("no"));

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
}
