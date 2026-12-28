package org.hib6498.auth_microservice.user;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.net.URI;
import java.time.Instant;
import org.hib6498.auth_microservice.exceptions.ApiException;
import org.hib6498.auth_microservice.exceptions.ErrorCode;
import org.hib6498.auth_microservice.ratelimit.AuthLimits;
import org.hib6498.auth_microservice.user.AuthService.Session;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Register, log in, and keep a login going. None of these read the Authorization header. */
@RestController
@RequestMapping("/auth")
public class AuthController {
  private final AuthService authService;
  private final RefreshCookies cookies;

  private final AuthLimits limits;

  public AuthController(AuthService authService, RefreshCookies cookies, AuthLimits limits) {
    this.limits = limits;
    this.authService = authService;
    this.cookies = cookies;
  }

  @PostMapping("/register")
  public ResponseEntity<RegisterResponse> register(
      @RequestBody RegisterRequest request, HttpServletRequest http) {
    limits.register(http.getRemoteAddr());
    RegisteredUser user =
        authService.register(
            request.username(), request.email(), request.password(), request.displayName());
    URI location = URI.create(http.getContextPath() + "/users/" + user.userId());
    return ResponseEntity.created(location)
        .body(
            new RegisterResponse(
                user.userId(), user.username(), user.displayName(), user.createdAt()));
  }

  @PostMapping("/login")
  public TokenResponse login(
      @RequestBody LoginRequest request, HttpServletRequest http, HttpServletResponse response) {
    limits.login(http.getRemoteAddr(), request.username());
    Session session = authService.login(request.username(), request.password());
    cookies.write(http, response, session.refreshToken());
    return new TokenResponse(session.accessToken(), session.expiresAt());
  }

  @PostMapping("/refresh")
  public TokenResponse refresh(HttpServletRequest http, HttpServletResponse response) {
    limits.refresh(http.getRemoteAddr());
    try {
      Session session = authService.refresh(cookies.read(http));
      cookies.write(http, response, session.refreshToken());
      return new TokenResponse(session.accessToken(), session.expiresAt());
    } catch (ApiException e) {
      // A cookie that cannot be used is of no further use to the browser either.
      if (e.getCode() == ErrorCode.REFRESH_TOKEN_INVALID) cookies.clear(http, response);
      throw e;
    }
  }

  @PostMapping("/logout")
  public ResponseEntity<Void> logout(HttpServletRequest http, HttpServletResponse response) {
    authService.logout(cookies.read(http));
    cookies.clear(http, response);
    return ResponseEntity.noContent().build();
  }

  public record RegisterRequest(
      String username, String email, String password, String displayName) {}

  public record RegisterResponse(
      Long userId, String username, String displayName, Instant createdAt) {}

  public record LoginRequest(String username, String password) {}

  public record TokenResponse(String accessToken, Instant expiresAt) {}
}
