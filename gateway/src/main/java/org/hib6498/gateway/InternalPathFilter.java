package org.hib6498.gateway;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/** Endpoints under /internal are for service-to-service calls and must not be reachable from outside. */
@Component
class InternalPathFilter extends OncePerRequestFilter {

  private static final String INTERNAL = "/api/v1/internal";

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    // the servlet path is decoded and normalised, so encoded or dotted spellings are caught too
    String path = request.getServletPath();
    if (path.equals(INTERNAL) || path.startsWith(INTERNAL + "/")) {
      response.sendError(HttpServletResponse.SC_NOT_FOUND);
      return;
    }
    chain.doFilter(request, response);
  }
}
