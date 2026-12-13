package org.hib6498.audio_streaming.exceptions;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** An auth_service outage reaches the client as 503 AUTH_UNAVAILABLE and reveals nothing else. */
class AuthUnavailableHandlingTest {

  private MockMvc mvc;

  @BeforeEach
  void setUp() {
    mvc =
        MockMvcBuilders.standaloneSetup(new Thrower())
            .setControllerAdvice(new ApiExceptionHandler())
            .build();
  }

  @Test
  void an_outage_is_503_with_its_code_and_the_fixed_sentence() throws Exception {
    mvc.perform(get("/test/outage"))
        .andExpect(status().isServiceUnavailable())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
        .andExpect(jsonPath("$.code").value("AUTH_UNAVAILABLE"))
        .andExpect(jsonPath("$.status").value(503))
        .andExpect(jsonPath("$.detail").value(ErrorCode.AUTH_UNAVAILABLE.defaultDetail()));
  }

  @Test
  void the_reason_and_the_cause_never_reach_the_client() throws Exception {
    mvc.perform(get("/test/outage"))
        .andExpect(content().string(not(containsString("10.0.0.5"))))
        .andExpect(content().string(not(containsString("Connection refused"))));
  }

  @RestController
  static class Thrower {
    @GetMapping("/test/outage")
    String outage() {
      throw new AuthUnavailableException(
          "auth_service at 10.0.0.5 is down", new RuntimeException("Connection refused"));
    }
  }
}
