package org.hib6498.auth_microservice.utils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.auth0.jwt.JWT;
import com.auth0.jwt.exceptions.JWTVerificationException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Clock;
import java.util.List;
import org.hib6498.common.security.TokenKeys;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Tokens say which key signed them, and a key can be replaced without logging anyone out. */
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

  private static JWTUtils utils(KeyPair signingWith, KeyPair... alsoAccepted) {
    List<RSAPublicKey> more = java.util.Arrays.stream(alsoAccepted).map(p -> pub(p)).toList();
    return new JWTUtils(
        new AuthRSAKeyPairs((RSAPrivateKey) signingWith.getPrivate(), pub(signingWith), more),
        Clock.systemUTC(),
        15);
  }

  @Test
  void every_token_names_the_key_that_signed_it() {
    String user = utils(oldPair).generateAccessToken(42L).token();
    String service = utils(oldPair).generateServiceToken("audio-service").token();

    assertThat(JWT.decode(user).getKeyId()).isEqualTo(TokenKeys.idOf(pub(oldPair)));
    assertThat(JWT.decode(service).getKeyId()).isEqualTo(TokenKeys.idOf(pub(oldPair)));
  }

  @Test
  void the_new_key_signs_and_the_old_key_is_still_accepted_until_its_tokens_expire() {
    String signedByOld = utils(oldPair).generateAccessToken(42L).token();
    JWTUtils changed = utils(newPair, oldPair);

    assertThat(changed.validateTokenAndRetrieveId(signedByOld, "User")).isEqualTo("42");
    assertThat(changed.validateTokenAndRetrieveId(changed.generateAccessToken(7L).token(), "User"))
        .isEqualTo("7");
    assertThat(JWT.decode(changed.generateAccessToken(7L).token()).getKeyId())
        .isEqualTo(TokenKeys.idOf(pub(newPair)));
  }

  @Test
  void once_the_old_key_is_removed_its_tokens_are_refused() {
    String signedByOld = utils(oldPair).generateAccessToken(42L).token();

    assertThatThrownBy(() -> utils(newPair).validateTokenAndRetrieveId(signedByOld, "User"))
        .isInstanceOf(JWTVerificationException.class);
  }

  @Test
  void settings_without_other_keys_behave_as_before() {
    JWTUtils plain =
        new JWTUtils(
            new AuthRSAKeyPairs((RSAPrivateKey) oldPair.getPrivate(), pub(oldPair)),
            Clock.systemUTC(),
            15);

    assertThat(plain.validateTokenAndRetrieveId(plain.generateAccessToken(1L).token(), "User"))
        .isEqualTo("1");
  }
}
