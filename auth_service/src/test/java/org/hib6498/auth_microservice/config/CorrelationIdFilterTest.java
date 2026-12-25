package org.hib6498.auth_microservice.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class CorrelationIdFilterTest {
  private final CorrelationIdFilter filter = new CorrelationIdFilter();

  /** Runs one request; returns the id the request saw in its logging context. */
  private String run(String suppliedId, MockHttpServletResponse response) throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest();
    if (suppliedId != null) request.addHeader(CorrelationIdFilter.HEADER, suppliedId);
    AtomicReference<String> seen = new AtomicReference<>();
    MockFilterChain chain =
        new MockFilterChain() {
          @Override
          public void doFilter(
              jakarta.servlet.ServletRequest req, jakarta.servlet.ServletResponse res) {
            seen.set(MDC.get(CorrelationIdFilter.MDC_KEY));
          }
        };
    filter.doFilter(request, response, chain);
    return seen.get();
  }

  @Test
  void a_request_without_an_id_gets_a_new_one_that_is_also_on_the_response() throws Exception {
    MockHttpServletResponse response = new MockHttpServletResponse();

    String seen = run(null, response);

    assertThat(seen).isNotBlank();
    assertThat(response.getHeader(CorrelationIdFilter.HEADER)).isEqualTo(seen);
  }

  @Test
  void an_id_supplied_by_the_caller_is_kept() throws Exception {
    MockHttpServletResponse response = new MockHttpServletResponse();

    String seen = run("web-checkout_42.a", response);

    assertThat(seen).isEqualTo("web-checkout_42.a");
    assertThat(response.getHeader(CorrelationIdFilter.HEADER)).isEqualTo("web-checkout_42.a");
  }

  @Test
  void an_id_that_could_inject_text_into_the_logs_is_replaced() throws Exception {
    for (String hostile : new String[] {"a\nb", "x y", "<script>", "a".repeat(65), ""}) {
      MockHttpServletResponse response = new MockHttpServletResponse();

      String seen = run(hostile, response);

      assertThat(seen)
          .as("for %s", hostile.length() > 20 ? "a long value" : hostile)
          .isNotEqualTo(hostile);
      assertThat(seen).matches("[0-9a-f-]{36}");
    }
  }

  @Test
  void the_logging_context_is_cleared_when_the_request_is_done() throws Exception {
    run("req-1", new MockHttpServletResponse());

    assertThat(MDC.get(CorrelationIdFilter.MDC_KEY)).isNull();
  }
}
