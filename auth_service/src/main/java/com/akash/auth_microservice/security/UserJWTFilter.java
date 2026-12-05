package com.akash.auth_microservice.security;

import com.akash.auth_microservice.exceptions.ApiException;
import com.akash.auth_microservice.exceptions.ErrorCode;
import com.akash.auth_microservice.user.User;
import com.akash.auth_microservice.user.UserService;
import com.akash.auth_microservice.utils.JWTUtils;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import lombok.NonNull;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class UserJWTFilter extends OncePerRequestFilter {
  @Autowired private ApiSecurityErrorHandler errorHandler;
  @Autowired private UserService userService;
  @Autowired private JWTUtils jwtUtils;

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

    User user;
    try {
      String userId = jwtUtils.validateTokenAndRetrieveId(jwt, JWTUtils.USER_SUBJECT);
      user = userService.findUserById(parseId(userId)).orElseThrow(UserJWTFilter::invalidToken);
    } catch (Exception e) {
      // a token that was sent and is wrong ends the request, on public endpoints too
      SecurityContextHolder.clearContext();
      errorHandler.resolve(request, response, e, HttpServletResponse.SC_UNAUTHORIZED);
      return;
    }

    SecurityContextHolder.getContext()
        .setAuthentication(
            new UsernamePasswordAuthenticationToken(user, null, user.getAuthorities()));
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
