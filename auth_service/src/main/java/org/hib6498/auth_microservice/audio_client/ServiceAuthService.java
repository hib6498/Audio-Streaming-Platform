package org.hib6498.auth_microservice.audio_client;

import org.hib6498.auth_microservice.exceptions.TooManyRequestsException;
import org.hib6498.auth_microservice.utils.AuthMetrics;
import org.hib6498.auth_microservice.utils.JWTUtils;
import org.hib6498.auth_microservice.utils.JWTUtils.AccessToken;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;

@org.springframework.stereotype.Service
public class ServiceAuthService {
  private final AuthenticationManager authenticationManager;
  private final JWTUtils jwtUtils;
  private final LoginThrottle throttle;
  private final AuthMetrics metrics;

  public ServiceAuthService(
      @Qualifier("serviceAuthManager") AuthenticationManager authenticationManager,
      JWTUtils jwtUtils,
      LoginThrottle throttle,
      AuthMetrics metrics) {
    this.authenticationManager = authenticationManager;
    this.jwtUtils = jwtUtils;
    this.throttle = throttle;
    this.metrics = metrics;
  }

  /**
   * Signs a service in. {@code source} is where the request came from: too many wrong secrets from
   * one source and it is refused for a while (see {@link LoginThrottle}).
   */
  public AccessToken login(String id, String secret, String source) {
    try {
      throttle.checkAllowed(source);
    } catch (TooManyRequestsException e) {
      metrics.serviceLoginThrottled();
      throw e;
    }
    Authentication auth;
    try {
      auth =
          authenticationManager.authenticate(new UsernamePasswordAuthenticationToken(id, secret));
    } catch (AuthenticationException e) {
      throttle.failed(source);
      metrics.serviceLogin(false);
      throw e;
    }
    throttle.succeeded(source);
    metrics.serviceLogin(true);
    Service client = (Service) auth.getPrincipal();
    return jwtUtils.generateServiceToken(client.getClientId());
  }
}
