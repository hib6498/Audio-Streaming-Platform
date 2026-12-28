package org.hib6498.auth_microservice.user;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.hib6498.auth_microservice.config.JacksonConfig;
import org.hib6498.auth_microservice.exceptions.ApiException;
import org.hib6498.auth_microservice.exceptions.ApiExceptionHandler;
import org.hib6498.auth_microservice.exceptions.ApiExceptionHandler.FieldIssue;
import org.hib6498.auth_microservice.exceptions.ErrorCode;
import org.hib6498.auth_microservice.exceptions.TooManyRequestsException;
import org.hib6498.auth_microservice.exceptions.ValidationFailedException;
import org.hib6498.auth_microservice.ratelimit.AuthLimits;
import org.hib6498.auth_microservice.refreshToken.RefreshTokenService.IssuedRefreshToken;
import org.hib6498.auth_microservice.user.AuthService.Session;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.json.JsonMapper;

/** The HTTP side of register, login, refresh and logout. The service is mocked. */
class AuthControllerTest {

  private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");
  private static final Instant ACCESS_EXPIRES = NOW.plusSeconds(900);
  private static final Instant REFRESH_EXPIRES = NOW.plusSeconds(7 * 24 * 3600);

  private final AuthService authService = mock(AuthService.class);
  private final AuthLimits limits = mock(AuthLimits.class);

  private MockMvc mvcWith(boolean secureCookie) {
    JsonMapper.Builder builder = JsonMapper.builder().configureForJackson2();
    new JacksonConfig().apiJsonCustomizer().customize(builder);
    RefreshCookies cookies = new RefreshCookies(secureCookie, Clock.fixed(NOW, ZoneOffset.UTC));
    return MockMvcBuilders.standaloneSetup(new AuthController(authService, cookies, limits))
        .setControllerAdvice(new ApiExceptionHandler())
        .setMessageConverters(new JacksonJsonHttpMessageConverter(builder))
        .build();
  }

  private MockMvc mvc;

  @BeforeEach
  void setUp() {
    mvc = mvcWith(true);
  }

  private static Session session() {
    return new Session(
        "access-jwt", ACCESS_EXPIRES, new IssuedRefreshToken("refresh-1", REFRESH_EXPIRES));
  }

  // ---------------------------------------------------------------- register

  @Test
  void registering_is_201_with_a_location_and_no_secrets_in_the_body() throws Exception {
    RegisteredUser user = new RegisteredUser(7L, "ada", "Ada", NOW);
    when(authService.register("ada", "ada@example.com", "correct horse", "Ada")).thenReturn(user);

    mvc.perform(
            post("/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"username\":\"ada\",\"email\":\"ada@example.com\","
                        + "\"password\":\"correct horse\",\"displayName\":\"Ada\"}"))
        .andExpect(status().isCreated())
        .andExpect(header().string("Location", "/users/7"))
        .andExpect(jsonPath("$.userId").value(7))
        .andExpect(jsonPath("$.username").value("ada"))
        .andExpect(jsonPath("$.displayName").value("Ada"))
        .andExpect(jsonPath("$.createdAt").value("2026-12-01T10:00:00Z"))
        .andExpect(jsonPath("$.password").doesNotExist())
        .andExpect(jsonPath("$.email").doesNotExist());
  }

  @Test
  void invalid_registration_is_422_with_every_problem_listed() throws Exception {
    when(authService.register(any(), any(), any(), any()))
        .thenThrow(
            new ValidationFailedException(
                List.of(
                    new FieldIssue("username", "is required"),
                    new FieldIssue("email", "is required"))));

    mvc.perform(post("/auth/register").contentType(MediaType.APPLICATION_JSON).content("{}"))
        .andExpect(status().isUnprocessableContent())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
        .andExpect(jsonPath("$.errors[0].field").value("username"))
        .andExpect(jsonPath("$.errors[1].field").value("email"));
  }

  @Test
  void a_taken_username_or_email_is_409_with_its_own_code() throws Exception {
    when(authService.register(any(), any(), any(), any()))
        .thenThrow(new ApiException(ErrorCode.USERNAME_TAKEN, "taken"))
        .thenThrow(new ApiException(ErrorCode.EMAIL_TAKEN, "taken"));

    mvc.perform(post("/auth/register").contentType(MediaType.APPLICATION_JSON).content("{}"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("USERNAME_TAKEN"));
    mvc.perform(post("/auth/register").contentType(MediaType.APPLICATION_JSON).content("{}"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("EMAIL_TAKEN"));
  }

  @Test
  void a_body_that_is_not_json_is_400() throws Exception {
    mvc.perform(post("/auth/register").contentType(MediaType.APPLICATION_JSON).content("{nope"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
  }

  // ---------------------------------------------------------------- login

  @Test
  void logging_in_returns_the_access_token_and_sets_the_refresh_cookie() throws Exception {
    when(authService.login("ada", "correct horse")).thenReturn(session());

    mvc.perform(
            post("/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"ada\",\"password\":\"correct horse\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.accessToken").value("access-jwt"))
        .andExpect(jsonPath("$.expiresAt").value("2026-12-01T10:15:00Z"))
        .andExpect(jsonPath("$.refreshToken").doesNotExist())
        .andExpect(header().string("Set-Cookie", containsString("jwtRT=refresh-1")))
        .andExpect(header().string("Set-Cookie", containsString("HttpOnly")))
        .andExpect(header().string("Set-Cookie", containsString("Secure")))
        .andExpect(header().string("Set-Cookie", containsString("SameSite=Lax")))
        .andExpect(header().string("Set-Cookie", containsString("Path=/auth")))
        .andExpect(header().string("Set-Cookie", containsString("Max-Age=604800")));
  }

  @Test
  void the_secure_flag_follows_the_environment() throws Exception {
    when(authService.login(any(), any())).thenReturn(session());

    mvcWith(false)
        .perform(
            post("/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"ada\",\"password\":\"p\"}"))
        .andExpect(status().isOk())
        .andExpect(header().string("Set-Cookie", not(containsString("Secure"))))
        .andExpect(header().string("Set-Cookie", containsString("HttpOnly")));
  }

  @Test
  void wrong_credentials_are_401_invalid_credentials_and_set_no_cookie() throws Exception {
    when(authService.login(any(), any())).thenThrow(new BadCredentialsException("no"));

    mvc.perform(
            post("/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"ada\",\"password\":\"wrong\"}"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"))
        .andExpect(header().doesNotExist("Set-Cookie"));
  }

  @Test
  void a_limited_login_never_reaches_the_password_check() throws Exception {
    doThrow(new TooManyRequestsException("slow down", Duration.ofMillis(1500)))
        .when(limits)
        .login(any(), any());

    mvc.perform(
            post("/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"ada\",\"password\":\"guess\"}"))
        .andExpect(status().isTooManyRequests())
        .andExpect(header().string("Retry-After", "2"));
    verifyNoInteractions(authService);
  }

  // ---------------------------------------------------------------- refresh

  @Test
  void refreshing_uses_the_cookie_and_replaces_it() throws Exception {
    when(authService.refresh("refresh-1"))
        .thenReturn(
            new Session(
                "access-2", ACCESS_EXPIRES, new IssuedRefreshToken("refresh-2", REFRESH_EXPIRES)));

    mvc.perform(post("/auth/refresh").cookie(new Cookie("jwtRT", "refresh-1")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.accessToken").value("access-2"))
        .andExpect(header().string("Set-Cookie", containsString("jwtRT=refresh-2")));
  }

  @Test
  void a_refresh_token_that_cannot_be_used_is_401_and_the_cookie_is_cleared() throws Exception {
    when(authService.refresh("used"))
        .thenThrow(new ApiException(ErrorCode.REFRESH_TOKEN_INVALID, "no"));

    mvc.perform(post("/auth/refresh").cookie(new Cookie("jwtRT", "used")))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("REFRESH_TOKEN_INVALID"))
        .andExpect(header().string("Set-Cookie", containsString("jwtRT=;")))
        .andExpect(header().string("Set-Cookie", containsString("Max-Age=0")));
  }

  @Test
  void refreshing_without_a_cookie_asks_the_service_with_null_and_is_401() throws Exception {
    when(authService.refresh(null))
        .thenThrow(new ApiException(ErrorCode.REFRESH_TOKEN_INVALID, "no"));

    mvc.perform(post("/auth/refresh"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("REFRESH_TOKEN_INVALID"));
  }

  // ---------------------------------------------------------------- logout

  @Test
  void logging_out_is_204_revokes_the_cookies_token_and_clears_the_cookie() throws Exception {
    mvc.perform(post("/auth/logout").cookie(new Cookie("jwtRT", "refresh-1")))
        .andExpect(status().isNoContent())
        .andExpect(content().string(""))
        .andExpect(header().string("Set-Cookie", containsString("Max-Age=0")));

    verify(authService).logout("refresh-1");
  }

  @Test
  void logging_out_without_a_cookie_is_still_204() throws Exception {
    mvc.perform(post("/auth/logout")).andExpect(status().isNoContent());

    verify(authService).logout(null);
  }
}
