package org.hib6498.auth_microservice.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import lombok.NonNull;
import org.hib6498.auth_microservice.audio_client.ServiceDetailsService;
import org.hib6498.auth_microservice.utils.JWTUtils;
import org.hib6498.common.security.ApiSecurityErrorHandler;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/** Authenticates calls from other services, on /internal only. */
@Component
public class ServiceJWTFilter extends OncePerRequestFilter {
  private final ApiSecurityErrorHandler errorHandler;
  private final ServiceDetailsService serviceDetailsService;
  private final JWTUtils jwtUtils;

  public ServiceJWTFilter(
      ApiSecurityErrorHandler errorHandler,
      ServiceDetailsService serviceDetailsService,
      JWTUtils jwtUtils) {
    this.errorHandler = errorHandler;
    this.serviceDetailsService = serviceDetailsService;
    this.jwtUtils = jwtUtils;
  }

  @Override
  protected boolean shouldNotFilter(@NonNull HttpServletRequest request) {
    return !UserJWTFilter.pathWithinContext(request).startsWith("/internal/");
  }

  @Override
  protected void doFilterInternal(
      @NonNull HttpServletRequest request,
      @NonNull HttpServletResponse response,
      @NonNull FilterChain filterChain)
      throws ServletException, IOException {

    String jwt = jwtUtils.extractAccessTokenFromRequest(request);
    if (jwt == null || jwt.isBlank()) {
      filterChain.doFilter(request, response);
      return;
    }

    UserDetails client;
    try {
      String clientId = jwtUtils.validateTokenAndRetrieveId(jwt, JWTUtils.SERVICE_SUBJECT);
      client = serviceDetailsService.loadUserByUsername(clientId);
    } catch (Exception e) {
      SecurityContextHolder.clearContext();
      errorHandler.resolve(request, response, e, HttpServletResponse.SC_UNAUTHORIZED);
      return;
    }

    SecurityContextHolder.getContext()
        .setAuthentication(
            new UsernamePasswordAuthenticationToken(
                client, client.getPassword(), client.getAuthorities()));
    filterChain.doFilter(request, response);
  }
}
