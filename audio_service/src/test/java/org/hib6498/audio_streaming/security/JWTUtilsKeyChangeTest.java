package org.hib6498.audio_streaming.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;
import com.auth0.jwt.exceptions.JWTVerificationException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.util.Date;
import java.util.List;
import org.hib6498.common.security.TokenKeys;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Replacing the signing key without logging anyone out. */
class JWTUtilsKeyChangeTest {
  private static KeyPair oldPair;
  private static KeyPair newPair;

  @BeforeAll
  static void generateKeys() throws Exception {
    KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
    generator.initialize(2048);
    oldPair = generator.generateKeyPair();
    newPair = generator.generateKeyPair();
  }

  private static RSAPublicKey pub(KeyPair pair) {
    return (RSAPublicKey) pair.getPublic();
  }

  private static String userToken(KeyPair pair, boolean withKeyId) {
    var builder =
        JWT.create()
            .withSubject("User")
            .withIssuer("a-ms")
            .withClaim("id", "42")
            .withExpiresAt(new Date(System.currentTimeMillis() + 60_000));
    if (withKeyId) builder.withKeyId(TokenKeys.idOf(pub(pair)));
    return builder.sign(Algorithm.RSA256(null, (RSAPrivateKey) pair.getPrivate()));
  }

  private static JWTUtils utils(KeyPair current, KeyPair... alsoAccepted) throws Exception {
    List<RSAPublicKey> more = java.util.Arrays.stream(alsoAccepted).map(p -> pub(p)).toList();
    return new JWTUtils(new AuthRSAPublicKey(pub(current), more));
  }

  @Test
  void while_the_key_is_changed_tokens_of_both_keys_are_accepted() throws Exception {
    JWTUtils utils = utils(oldPair, newPair);

    assertThat(utils.validateTokenAndRetrieveUser(userToken(oldPair, true)).userId())
        .isEqualTo(42L);
    assertThat(utils.validateTokenAndRetrieveUser(userToken(newPair, true)).userId())
        .isEqualTo(42L);
  }

  @Test
  void after_the_change_a_token_of_the_removed_key_is_refused() throws Exception {
    JWTUtils utils = utils(newPair);

    assertThatThrownBy(() -> utils.validateTokenAndRetrieveUser(userToken(oldPair, true)))
        .isInstanceOf(JWTVerificationException.class);
  }

  @Test
  void a_token_from_before_key_ids_still_works_with_the_current_key() throws Exception {
    JWTUtils utils = utils(oldPair);

    assertThat(utils.validateTokenAndRetrieveUser(userToken(oldPair, false)).userId())
        .isEqualTo(42L);
  }

  @Test
  void a_key_id_cannot_be_used_to_get_a_token_past_the_signature_check() throws Exception {
    // signed by the new key but claiming the old key's id: the old key cannot verify it
    String forged =
        JWT.create()
            .withKeyId(TokenKeys.idOf(pub(oldPair)))
            .withSubject("User")
            .withIssuer("a-ms")
            .withClaim("id", "42")
            .withExpiresAt(new Date(System.currentTimeMillis() + 60_000))
            .sign(Algorithm.RSA256(null, (RSAPrivateKey) newPair.getPrivate()));
    JWTUtils utils = utils(oldPair, newPair);

    assertThatThrownBy(() -> utils.validateTokenAndRetrieveUser(forged))
        .isInstanceOf(JWTVerificationException.class);
  }

  @Test
  void something_that_is_not_a_token_is_refused_not_a_crash() throws Exception {
    assertThatThrownBy(() -> utils(oldPair).validateTokenAndRetrieveUser("not.a.token"))
        .isInstanceOf(JWTVerificationException.class);
  }
}
