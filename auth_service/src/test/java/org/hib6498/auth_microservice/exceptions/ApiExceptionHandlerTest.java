package org.hib6498.auth_microservice.exceptions;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.auth0.jwt.exceptions.JWTVerificationException;
import com.auth0.jwt.exceptions.TokenExpiredException;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** How every kind of failure in this service turns into the contract's problem+json. */
class ApiExceptionHandlerTest {

  @RestController
  static class Thrower {
    @GetMapping("/boom/{kind}")
    String boom(@PathVariable String kind) {
      switch (kind) {
        case "credentials" -> throw new BadCredentialsException("secret detail");
        case "unauthenticated" -> throw new InsufficientAuthenticationException("needs login");
        case "expired" -> throw new TokenExpiredException("expired", Instant.EPOCH);
        case "invalid" -> throw new JWTVerificationException("bad signature");
        case "storage" ->
            throw new StorageException("disk full at /var/avatars", new RuntimeException());
        case "api" -> throw new ApiException(ErrorCode.USER_NOT_FOUND, "No such user.");
        default -> throw new IllegalStateException("database password is hunter2");
      }
    }

    @GetMapping("/only-get")
    String onlyGet() {
      return "ok";
    }
  }

  private MockMvc mvc;

  @BeforeEach
  void setUp() {
    mvc =
        MockMvcBuilders.standaloneSetup(new Thrower())
            .setControllerAdvice(new ApiExceptionHandler())
            .build();
  }

  @Test
  void a_wrong_password_and_an_unknown_user_are_one_answer_that_reveals_nothing() throws Exception {
    mvc.perform(get("/boom/credentials"))
        .andExpect(status().isUnauthorized())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
        .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"))
        .andExpect(content().string(not(containsString("secret detail"))));
  }

  @Test
  void other_authentication_failures_are_401_unauthenticated() throws Exception {
    mvc.perform(get("/boom/unauthenticated"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
  }

  @Test
  void token_problems_are_401_with_their_own_codes() throws Exception {
    mvc.perform(get("/boom/expired"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("TOKEN_EXPIRED"));
    mvc.perform(get("/boom/invalid"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("TOKEN_INVALID"));
  }

  @Test
  void an_api_exception_keeps_its_code_and_message() throws Exception {
    mvc.perform(get("/boom/api"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("USER_NOT_FOUND"))
        .andExpect(jsonPath("$.detail").value("No such user."));
  }

  @Test
  void a_storage_failure_is_503_and_does_not_leak_the_path() throws Exception {
    mvc.perform(get("/boom/storage"))
        .andExpect(status().isServiceUnavailable())
        .andExpect(jsonPath("$.code").value("STORAGE_UNAVAILABLE"))
        .andExpect(content().string(not(containsString("/var/avatars"))));
  }

  @Test
  void an_unexpected_failure_is_a_generic_500_that_leaks_nothing() throws Exception {
    mvc.perform(get("/boom/anything"))
        .andExpect(status().isInternalServerError())
        .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
        .andExpect(content().string(not(containsString("hunter2"))));
  }

  @Test
  void the_wrong_method_is_405_with_its_own_code() throws Exception {
    mvc.perform(post("/only-get"))
        .andExpect(status().isMethodNotAllowed())
        .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
  }
}
