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
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class TokenKeysTest {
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

  private static String tokenSignedWith(KeyPair pair, String keyId) {
    var builder = JWT.create().withSubject("User");
    if (keyId != null) builder.withKeyId(keyId);
    return builder.sign(Algorithm.RSA256(null, (RSAPrivateKey) pair.getPrivate()));
  }

  @Test
  void a_key_id_is_the_same_every_time_and_differs_between_keys() {
    assertThat(TokenKeys.idOf(pub(oldPair))).isEqualTo(TokenKeys.idOf(pub(oldPair)));
    assertThat(TokenKeys.idOf(pub(oldPair))).isNotEqualTo(TokenKeys.idOf(pub(newPair)));
    assertThat(TokenKeys.idOf(pub(oldPair))).hasSize(22).matches("[A-Za-z0-9_-]+");
  }

  @Test
  void a_token_is_checked_with_the_key_its_header_names() {
    TokenKeys keys = new TokenKeys(pub(newPair), List.of(pub(oldPair)));

    var viaOld = JWT.decode(tokenSignedWith(oldPair, TokenKeys.idOf(pub(oldPair))));
    var viaNew = JWT.decode(tokenSignedWith(newPair, TokenKeys.idOf(pub(newPair))));

    assertThat(keys.forToken(viaOld)).isEqualTo(pub(oldPair));
    assertThat(keys.forToken(viaNew)).isEqualTo(pub(newPair));
  }

  @Test
  void a_token_without_a_key_id_is_checked_with_the_current_key() {
    TokenKeys keys = new TokenKeys(pub(newPair), List.of(pub(oldPair)));

    assertThat(keys.forToken(JWT.decode(tokenSignedWith(newPair, null)))).isEqualTo(pub(newPair));
  }

  @Test
  void a_token_naming_a_key_we_do_not_have_is_refused() {
    TokenKeys keys = new TokenKeys(pub(newPair), List.of());

    var stranger = JWT.decode(tokenSignedWith(oldPair, TokenKeys.idOf(pub(oldPair))));

    assertThatThrownBy(() -> keys.forToken(stranger)).isInstanceOf(JWTVerificationException.class);
  }

  @Test
  void every_accepted_key_is_counted() {
    assertThat(new TokenKeys(pub(newPair), List.of()).size()).isEqualTo(1);
    assertThat(new TokenKeys(pub(newPair), List.of(pub(oldPair))).size()).isEqualTo(2);
  }
}
