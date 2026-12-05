package com.akash.auth_microservice.audio_client;

import com.akash.auth_microservice.utils.JWTUtils;
import com.akash.auth_microservice.utils.JWTUtils.AccessToken;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;

@org.springframework.stereotype.Service
public class ServiceAuthService {
  private final AuthenticationManager authenticationManager;
  private final JWTUtils jwtUtils;

  public ServiceAuthService(
      @Qualifier("serviceAuthManager") AuthenticationManager authenticationManager,
      JWTUtils jwtUtils) {
    this.authenticationManager = authenticationManager;
    this.jwtUtils = jwtUtils;
  }

  public AccessToken login(String id, String secret) {
    Authentication auth =
        authenticationManager.authenticate(new UsernamePasswordAuthenticationToken(id, secret));
    Service client = (Service) auth.getPrincipal();
    return jwtUtils.generateServiceToken(client.getClientId());
  }
}
