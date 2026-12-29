package org.hib6498.audio_streaming.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import lombok.NonNull;
import org.hib6498.common.security.ApiSecurityErrorHandler;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class JWTFilter extends OncePerRequestFilter {
  private final ApiSecurityErrorHandler errorHandler;
  private final JWTUtils jwtUtils;

  public JWTFilter(ApiSecurityErrorHandler errorHandler, JWTUtils jwtUtils) {
    this.errorHandler = errorHandler;
    this.jwtUtils = jwtUtils;
  }

  @Override
  protected void doFilterInternal(
      @NonNull HttpServletRequest request,
      @NonNull HttpServletResponse response,
      @NonNull FilterChain filterChain)
      throws ServletException, IOException {

    String jwt = jwtUtils.extractJwtFromRequest(request);

    // no token: carry on as anonymous (the authorization rules decide if that is allowed)
    if (jwt == null || jwt.isBlank()) {
      filterChain.doFilter(request, response);
      return;
    }

    AuthenticatedUser caller;
    try {
      caller = jwtUtils.validateTokenAndRetrieveUser(jwt);
    } catch (Exception e) {
      // a token that was sent and is wrong ends the request, on public endpoints too
      SecurityContextHolder.clearContext();
      errorHandler.resolve(request, response, e, HttpServletResponse.SC_UNAUTHORIZED);
      return;
    }

    if (SecurityContextHolder.getContext().getAuthentication() == null) {
      UsernamePasswordAuthenticationToken authToken =
          new UsernamePasswordAuthenticationToken(caller, null, List.of());
      SecurityContextHolder.getContext().setAuthentication(authToken);
    }
    filterChain.doFilter(request, response);
  }
}
