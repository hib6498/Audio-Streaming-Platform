package org.hib6498.auth_microservice.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import lombok.NonNull;
import org.hib6498.auth_microservice.exceptions.ApiException;
import org.hib6498.auth_microservice.exceptions.ErrorCode;
import org.hib6498.auth_microservice.user.AuthenticatedUser;
import org.hib6498.auth_microservice.user.UserService;
import org.hib6498.auth_microservice.utils.JWTUtils;
import org.hib6498.common.security.ApiSecurityErrorHandler;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class UserJWTFilter extends OncePerRequestFilter {
  private final ApiSecurityErrorHandler errorHandler;
  private final UserService userService;
  private final JWTUtils jwtUtils;

  public UserJWTFilter(
      ApiSecurityErrorHandler errorHandler, UserService userService, JWTUtils jwtUtils) {
    this.errorHandler = errorHandler;
    this.userService = userService;
    this.jwtUtils = jwtUtils;
  }

  /** The /auth endpoints ignore the Authorization header; service calls have their own filter. */
  @Override
  protected boolean shouldNotFilter(@NonNull HttpServletRequest request) {
    String path = pathWithinContext(request);
    return path.startsWith(PublicEndpoints.AUTH_PREFIX) || path.startsWith("/internal/");
  }

  @Override
  protected void doFilterInternal(
      @NonNull HttpServletRequest request,
      @NonNull HttpServletResponse response,
      @NonNull FilterChain filterChain)
      throws ServletException, IOException {

    String jwt = jwtUtils.extractAccessTokenFromRequest(request);

    // no token: carry on as anonymous (the authorization rules decide if that is allowed)
    if (jwt == null || jwt.isBlank()) {
      filterChain.doFilter(request, response);
      return;
    }

    AuthenticatedUser caller;
    try {
      String subject = jwtUtils.validateTokenAndRetrieveId(jwt, JWTUtils.USER_SUBJECT);
      Long userId = parseId(subject);
      // A token for a user that no longer exists is as good as no token.
      if (!userService.exists(userId)) throw invalidToken();
      caller = new AuthenticatedUser(userId);
    } catch (Exception e) {
      // a token that was sent and is wrong ends the request, on public endpoints too
      SecurityContextHolder.clearContext();
      errorHandler.resolve(request, response, e, HttpServletResponse.SC_UNAUTHORIZED);
      return;
    }

    SecurityContextHolder.getContext()
        .setAuthentication(new UsernamePasswordAuthenticationToken(caller, null, List.of()));
    filterChain.doFilter(request, response);
  }

  private static Long parseId(String id) {
    try {
      return Long.valueOf(id);
    } catch (NumberFormatException e) {
      throw invalidToken();
    }
  }

  private static ApiException invalidToken() {
    return new ApiException(ErrorCode.TOKEN_INVALID, ErrorCode.TOKEN_INVALID.defaultDetail());
  }

  static String pathWithinContext(HttpServletRequest request) {
    String uri = request.getRequestURI();
    String context = request.getContextPath();
    return context != null && !context.isEmpty() && uri.startsWith(context)
        ? uri.substring(context.length())
        : uri;
  }
}
