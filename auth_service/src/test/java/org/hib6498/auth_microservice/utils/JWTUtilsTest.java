package org.hib6498.auth_microservice.utils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.auth0.jwt.JWT;
import com.auth0.jwt.exceptions.JWTVerificationException;
import com.auth0.jwt.exceptions.TokenExpiredException;
import com.auth0.jwt.interfaces.DecodedJWT;
import jakarta.servlet.http.HttpServletRequest;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.hib6498.auth_microservice.utils.JWTUtils.AccessToken;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class JWTUtilsTest {
  private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");

  private static KeyPair keyPair;

  @BeforeAll
  static void generateKeys() throws Exception {
    KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
    generator.initialize(2048);
    keyPair = generator.generateKeyPair();
  }

  private static JWTUtils utilsAt(Instant now, int minutes) {
    AuthRSAKeyPairs keys =
        new AuthRSAKeyPairs(
            (RSAPrivateKey) keyPair.getPrivate(), (RSAPublicKey) keyPair.getPublic());
    return new JWTUtils(keys, Clock.fixed(now, ZoneOffset.UTC), minutes);
  }

  @Test
  void an_access_token_carries_the_user_id_and_expires_after_the_configured_minutes() {
    AccessToken token = utilsAt(NOW, 15).generateAccessToken(42L);

    DecodedJWT jwt = JWT.decode(token.token());
    assertThat(jwt.getSubject()).isEqualTo("User");
    assertThat(jwt.getClaim("id").asString()).isEqualTo("42");
    assertThat(token.expiresAt()).isEqualTo(NOW.plusSeconds(15 * 60));
    assertThat(jwt.getExpiresAt().toInstant()).isEqualTo(token.expiresAt());
  }

  @Test
  void a_user_token_validates_as_a_user_token_and_gives_back_the_id() {
    JWTUtils utils = utilsAt(Instant.now(), 15);

    String id = utils.validateTokenAndRetrieveId(utils.generateAccessToken(42L).token(), "User");

    assertThat(id).isEqualTo("42");
  }

  @Test
  void a_user_token_is_not_a_service_token_and_the_other_way_round() {
    JWTUtils utils = utilsAt(Instant.now(), 15);
    String userToken = utils.generateAccessToken(42L).token();
    String serviceToken = utils.generateServiceToken("audio-service").token();

    assertThatThrownBy(() -> utils.validateTokenAndRetrieveId(userToken, "service"))
        .isInstanceOf(JWTVerificationException.class);
    assertThatThrownBy(() -> utils.validateTokenAndRetrieveId(serviceToken, "User"))
        .isInstanceOf(JWTVerificationException.class);
    assertThat(utils.validateTokenAndRetrieveId(serviceToken, "service"))
        .isEqualTo("audio-service");
  }

  @Test
  void an_expired_token_is_rejected_as_expired() {
    String old = utilsAt(Instant.now().minusSeconds(3600), 15).generateAccessToken(42L).token();

    assertThatThrownBy(() -> utilsAt(Instant.now(), 15).validateTokenAndRetrieveId(old, "User"))
        .isInstanceOf(TokenExpiredException.class);
  }

  @Test
  void a_token_signed_with_another_key_is_rejected() throws Exception {
    KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
    generator.initialize(2048);
    KeyPair other = generator.generateKeyPair();
    JWTUtils attacker =
        new JWTUtils(
            new AuthRSAKeyPairs(
                (RSAPrivateKey) other.getPrivate(), (RSAPublicKey) other.getPublic()),
            Clock.systemUTC(),
            15);
    String forged = attacker.generateAccessToken(1L).token();

    assertThatThrownBy(() -> utilsAt(Instant.now(), 15).validateTokenAndRetrieveId(forged, "User"))
        .isInstanceOf(JWTVerificationException.class);
  }

  @Test
  void the_token_is_read_from_a_bearer_header_only() {
    JWTUtils utils = utilsAt(NOW, 15);
    HttpServletRequest bearer = mock(HttpServletRequest.class);
    when(bearer.getHeader("Authorization")).thenReturn("Bearer abc");
    HttpServletRequest basic = mock(HttpServletRequest.class);
    when(basic.getHeader("Authorization")).thenReturn("Basic abc");

    assertThat(utils.extractAccessTokenFromRequest(bearer)).isEqualTo("abc");
    assertThat(utils.extractAccessTokenFromRequest(basic)).isNull();
    assertThat(utils.extractAccessTokenFromRequest(mock(HttpServletRequest.class))).isNull();
  }
}
