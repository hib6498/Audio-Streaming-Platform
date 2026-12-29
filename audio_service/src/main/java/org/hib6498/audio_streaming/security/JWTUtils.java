package org.hib6498.audio_streaming.security;

import com.auth0.jwt.JWT;
import com.auth0.jwt.JWTVerifier;
import com.auth0.jwt.algorithms.Algorithm;
import com.auth0.jwt.exceptions.JWTVerificationException;
import com.auth0.jwt.interfaces.DecodedJWT;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.security.NoSuchAlgorithmException;
import java.security.spec.InvalidKeySpecException;
import org.hib6498.common.security.TokenKeys;
import org.springframework.stereotype.Component;

@Component
public class JWTUtils {
  private final TokenKeys keys;

  public JWTUtils(AuthRSAPublicKey authRSAPublicKey)
      throws IOException, NoSuchAlgorithmException, InvalidKeySpecException {
    keys = new TokenKeys(authRSAPublicKey.publicKey(), authRSAPublicKey.additionalPublicKeys());
  }

  public AuthenticatedUser validateTokenAndRetrieveUser(String token)
      throws JWTVerificationException {
    // decoded first, only to read which key signed it; the signature is checked next
    DecodedJWT decoded = JWT.decode(token);
    JWTVerifier verifier =
        JWT.require(Algorithm.RSA256(keys.forToken(decoded)))
            .withSubject("User")
            .withIssuer("a-ms")
            .build();
    DecodedJWT jwt = verifier.verify(decoded);

    long userId;
    try {
      userId = Long.parseLong(jwt.getClaim("id").asString());
    } catch (NumberFormatException e) {
      // a missing or non-numeric id is a bad token (401), not a server error
      throw new JWTVerificationException("The token has no valid user id.");
    }
    return new AuthenticatedUser(userId);
  }

  public String extractJwtFromRequest(HttpServletRequest request) {
    String authHeader = request.getHeader("Authorization");
    if (authHeader != null && authHeader.startsWith("Bearer ")) {
      return authHeader.substring(7); // Remove "Bearer "
    }

    //    if (request.getCookies() != null) {
    //      for (Cookie cookie : request.getCookies()) {
    //        if ("jwtAccessToken".equals(cookie.getName())) {
    //          return cookie.getValue();
    //        }
    //      }
    //    }

    return null;
  }
}
