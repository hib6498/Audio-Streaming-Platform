package com.akash.auth_microservice.security;

import com.akash.auth_microservice.refreshToken.RefreshTokenService.IssuedRefreshToken;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Clock;
import java.time.Duration;
import java.util.Arrays;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

/**
 * The refresh token's cookie: HttpOnly, SameSite=Lax, and sent only to the /auth endpoints. Secure
 * is per environment (REFRESH_COOKIE_SECURE): on by default, off for plain-HTTP development.
 */
@Component
public class RefreshCookies {
  public static final String NAME = "jwtRT";

  private final boolean secure;
  private final Clock clock;

  public RefreshCookies(@Value("${REFRESH_COOKIE_SECURE:true}") boolean secure, Clock clock) {
    this.secure = secure;
    this.clock = clock;
  }

  public void write(
      HttpServletRequest request, HttpServletResponse response, IssuedRefreshToken token) {
    Duration maxAge = Duration.between(clock.instant(), token.expiresAt());
    add(response, build(request, token.token(), maxAge));
  }

  public void clear(HttpServletRequest request, HttpServletResponse response) {
    add(response, build(request, "", Duration.ZERO));
  }

  /** The cookie's value, or null if the request has none. */
  public String read(HttpServletRequest request) {
    Cookie[] cookies = request.getCookies();
    if (cookies == null) return null;
    return Arrays.stream(cookies)
        .filter(cookie -> NAME.equals(cookie.getName()))
        .map(Cookie::getValue)
        .findFirst()
        .orElse(null);
  }

  private ResponseCookie build(HttpServletRequest request, String value, Duration maxAge) {
    // The path includes the context path, so it stays right wherever the service is mounted.
    return ResponseCookie.from(NAME, value)
        .httpOnly(true)
        .secure(secure)
        .sameSite("Lax")
        .path(request.getContextPath() + "/auth")
        .maxAge(maxAge)
        .build();
  }

  private static void add(HttpServletResponse response, ResponseCookie cookie) {
    response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
  }
}
