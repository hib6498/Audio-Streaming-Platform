package org.hib6498.gateway;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Settles the request id at the edge, so that the gateway's log lines and the service's carry the
 * same one. The response header is left to the service, which echoes the id; setting it here too
 * would send it twice.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
class CorrelationIdFilter extends OncePerRequestFilter {

  static final String HEADER = "X-Correlation-Id";
  static final String MDC_KEY = "correlationId";
  private static final Pattern ACCEPTABLE = Pattern.compile("[A-Za-z0-9._-]{1,64}");

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    String supplied = request.getHeader(HEADER);
    String id =
        supplied != null && ACCEPTABLE.matcher(supplied).matches()
            ? supplied
            : UUID.randomUUID().toString();
    MDC.put(MDC_KEY, id);
    try {
      chain.doFilter(withId(request, id), response);
    } finally {
      MDC.remove(MDC_KEY);
    }
  }

  private static HttpServletRequest withId(HttpServletRequest request, String id) {
    return new HttpServletRequestWrapper(request) {
      @Override
      public String getHeader(String name) {
        return HEADER.equalsIgnoreCase(name) ? id : super.getHeader(name);
      }

      @Override
      public Enumeration<String> getHeaders(String name) {
        return HEADER.equalsIgnoreCase(name)
            ? Collections.enumeration(List.of(id))
            : super.getHeaders(name);
      }

      @Override
      public Enumeration<String> getHeaderNames() {
        Set<String> names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        names.addAll(Collections.list(super.getHeaderNames()));
        names.add(HEADER);
        return Collections.enumeration(names);
      }
    };
  }
}
