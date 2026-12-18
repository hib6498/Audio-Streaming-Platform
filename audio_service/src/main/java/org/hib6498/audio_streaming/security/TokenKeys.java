package org.hib6498.audio_streaming.security;

import com.auth0.jwt.exceptions.JWTVerificationException;
import com.auth0.jwt.interfaces.DecodedJWT;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.interfaces.RSAPublicKey;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The public keys a program accepts tokens from, found by the {@code kid} in the token's header.
 *
 * <p>A key's id is derived from the key itself (the first 16 bytes of the SHA-256 of its encoded
 * form, base64url), so the issuer and every verifier compute the same id with nothing to
 * configure or keep in step. Several keys can be accepted at once, which is what lets a key be
 * replaced without logging everyone out: see {@code contracts/tokens/README.md}.
 *
 * <p>A token without a {@code kid} (issued before ids existed) is checked against the current key.
 */
public final class TokenKeys {
  private final RSAPublicKey current;
  private final Map<String, RSAPublicKey> byId = new HashMap<>();

  public TokenKeys(RSAPublicKey current, List<RSAPublicKey> alsoAccepted) {
    this.current = current;
    byId.put(idOf(current), current);
    for (RSAPublicKey key : alsoAccepted) {
      byId.put(idOf(key), key);
    }
  }

  /** The id that goes into the header of tokens signed for this key. */
  public static String idOf(RSAPublicKey key) {
    try {
      byte[] hash = MessageDigest.getInstance("SHA-256").digest(key.getEncoded());
      return Base64.getUrlEncoder().withoutPadding().encodeToString(Arrays.copyOf(hash, 16));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("SHA-256 is always available", e);
    }
  }

  /** The key this token must be checked with; throws if the token names a key we do not have. */
  public RSAPublicKey forToken(DecodedJWT token) throws JWTVerificationException {
    String id = token.getKeyId();
    if (id == null) return current;
    RSAPublicKey key = byId.get(id);
    if (key == null) {
      throw new JWTVerificationException("The token was signed with a key that is not accepted.");
    }
    return key;
  }

  /** How many keys are accepted (for logs). */
  public int size() {
    return byId.size();
  }

  @Override
  public String toString() {
    return "TokenKeys" + byId.keySet();
  }
}
