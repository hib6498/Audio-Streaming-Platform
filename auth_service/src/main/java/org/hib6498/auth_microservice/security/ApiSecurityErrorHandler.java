package org.hib6498.auth_microservice.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerExceptionResolver;
import org.springframework.web.servlet.ModelAndView;

/**
 * Security rejections happen before any controller runs. This hands them to the normal exception
 * handler, so a 401 or 403 from the security filters looks exactly like every other error.
 */
@Component
public class ApiSecurityErrorHandler implements AuthenticationEntryPoint, AccessDeniedHandler {
  private final HandlerExceptionResolver exceptionResolver;

  public ApiSecurityErrorHandler(
      @Qualifier("handlerExceptionResolver") HandlerExceptionResolver exceptionResolver) {
    this.exceptionResolver = exceptionResolver;
  }

  /** No valid login for a protected endpoint. */
  @Override
  public void commence(
      HttpServletRequest request, HttpServletResponse response, AuthenticationException ex) {
    resolve(request, response, ex, HttpServletResponse.SC_UNAUTHORIZED);
  }

  /** Logged in, but not allowed. */
  @Override
  public void handle(
      HttpServletRequest request, HttpServletResponse response, AccessDeniedException ex) {
    resolve(request, response, ex, HttpServletResponse.SC_FORBIDDEN);
  }

  /** Writes the error response; if nothing could, at least sets the status. */
  public void resolve(
      HttpServletRequest request, HttpServletResponse response, Exception ex, int fallbackStatus) {
    ModelAndView resolved = exceptionResolver.resolveException(request, response, null, ex);
    if (resolved == null && !response.isCommitted()) {
      response.setStatus(fallbackStatus);
    }
  }
}
