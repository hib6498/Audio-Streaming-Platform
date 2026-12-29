package org.hib6498.auth_microservice.utils;

import com.auth0.jwt.JWT;
import com.auth0.jwt.JWTVerifier;
import com.auth0.jwt.algorithms.Algorithm;
import com.auth0.jwt.exceptions.JWTVerificationException;
import com.auth0.jwt.interfaces.DecodedJWT;
import jakarta.servlet.http.HttpServletRequest;
import java.security.interfaces.RSAPrivateKey;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import org.hib6498.common.security.TokenKeys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Signs and checks access tokens (users) and service tokens (other services). Refresh tokens are
 * not JWTs: see RefreshTokenService.
 */
@Component
public class JWTUtils {
  public static final String USER_SUBJECT = "User";
  public static final String SERVICE_SUBJECT = "service";
  private static final String ISSUER = "a-ms";

  /** A signed token and the moment it stops working. */
  public record AccessToken(String token, Instant expiresAt) {}

  private final RSAPrivateKey privateKey;
  private final String keyId;
  private final TokenKeys keys;
  private final Clock clock;
  private final Duration accessTokenLifetime;

  public JWTUtils(
      AuthRSAKeyPairs keyPairs,
      Clock clock,
      @Value("${ACCESS_TOKEN_EXPIRATION}") int accessTokenExpirationInMinutes) {
    this.privateKey = keyPairs.privateKey();
    this.keyId = TokenKeys.idOf(keyPairs.publicKey());
    this.keys = new TokenKeys(keyPairs.publicKey(), keyPairs.additionalPublicKeys());
    this.clock = clock;
    this.accessTokenLifetime = Duration.ofMinutes(accessTokenExpirationInMinutes);
  }

  public AccessToken generateAccessToken(Long userId) {
    return issue(userId.toString(), USER_SUBJECT);
  }

  public AccessToken generateServiceToken(String clientId) {
    return issue(clientId, SERVICE_SUBJECT);
  }

  private AccessToken issue(String id, String subject) {
    Instant issuedAt = clock.instant();
    Instant expiresAt = issuedAt.plus(accessTokenLifetime);
    String token =
        JWT.create()
            .withKeyId(keyId)
            .withSubject(subject)
            .withClaim("id", id)
            .withIssuedAt(Date.from(issuedAt))
            .withIssuer(ISSUER)
            .withExpiresAt(Date.from(expiresAt))
            .sign(Algorithm.RSA256(privateKey));
    return new AccessToken(token, expiresAt);
  }

  /** The id inside a token of the given subject; throws if it is not valid. */
  public String validateTokenAndRetrieveId(String token, String subject)
      throws JWTVerificationException {
    // decoded first, only to read which key signed it; the signature is checked next
    DecodedJWT decoded = JWT.decode(token);
    JWTVerifier verifier =
        JWT.require(Algorithm.RSA256(keys.forToken(decoded)))
            .withSubject(subject)
            .withIssuer(ISSUER)
            .build();
    DecodedJWT jwt = verifier.verify(decoded);
    return jwt.getClaim("id").asString();
  }

  public String extractAccessTokenFromRequest(HttpServletRequest request) {
    String authHeader = request.getHeader("Authorization");
    if (authHeader != null && authHeader.startsWith("Bearer ")) {
      return authHeader.substring(7);
    }
    return null;
  }
}
