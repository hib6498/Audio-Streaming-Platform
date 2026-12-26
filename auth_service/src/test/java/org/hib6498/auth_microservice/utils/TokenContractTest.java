package org.hib6498.auth_microservice.utils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.auth0.jwt.JWT;
import com.auth0.jwt.exceptions.JWTVerificationException;
import com.auth0.jwt.exceptions.TokenExpiredException;
import com.auth0.jwt.interfaces.DecodedJWT;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Iterator;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The tokens auth_service issues and checks, against the golden file in contracts/tokens. The
 * audio_service tests read the same file, so a change here that audio_service does not follow fails
 * a test, not production. Rules: contracts/tokens/README.md.
 */
class TokenContractTest {
  private static final Path GOLDEN = Path.of("../contracts/tokens/access-tokens.v1.json");

  private static JsonNode golden;
  private static JWTUtils verifier;

  @BeforeAll
  static void load() throws Exception {
    assertThat(GOLDEN).as("run the tests from auth_service/").exists();
    golden = JsonMapper.builder().build().readTree(Files.readString(GOLDEN));
    // Only the public half: these tokens were signed elsewhere, and are only checked here.
    RSAPublicKey publicKey = publicKey(golden.get("publicKeyPem").asString());
    verifier =
        new JWTUtils(
            new AuthRSAKeyPairs(null, publicKey), Clock.fixed(Instant.now(), ZoneOffset.UTC), 15);
  }

  @Test
  void each_golden_token_is_accepted_only_for_the_subject_it_carries_and_only_when_it_is_good() {
    Iterator<Map.Entry<String, JsonNode>> tokens = golden.get("tokens").properties().iterator();
    while (tokens.hasNext()) {
      Map.Entry<String, JsonNode> entry = tokens.next();
      JsonNode token = entry.getValue();
      String value = token.get("token").asString();
      String acceptedAs = token.get("acceptedAs").asString(null);

      for (String subject : new String[] {JWTUtils.USER_SUBJECT, JWTUtils.SERVICE_SUBJECT}) {
        String label = entry.getKey() + " as " + subject;
        if (subject.equals(acceptedAs)) {
          assertThat(verifier.validateTokenAndRetrieveId(value, subject))
              .as(label)
              .isEqualTo(token.get("id").asString());
        } else if ("expired".equals(token.get("rejection").asString(null))
            && JWTUtils.USER_SUBJECT.equals(subject)) {
          assertThatThrownBy(() -> verifier.validateTokenAndRetrieveId(value, subject))
              .as(label)
              .isInstanceOf(TokenExpiredException.class);
        } else {
          assertThatThrownBy(() -> verifier.validateTokenAndRetrieveId(value, subject))
              .as(label)
              .isInstanceOf(JWTVerificationException.class);
        }
      }
    }
  }

  @Test
  void the_contract_says_what_this_service_uses() {
    assertThat(golden.get("algorithm").asString()).isEqualTo("RS256");
    assertThat(golden.get("userSubject").asString()).isEqualTo(JWTUtils.USER_SUBJECT);
    assertThat(golden.get("serviceSubject").asString()).isEqualTo(JWTUtils.SERVICE_SUBJECT);
    assertThat(golden.get("idClaim").asString()).isEqualTo("id");
  }

  @Test
  void the_tokens_this_service_issues_have_the_shape_the_contract_describes() throws Exception {
    KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
    generator.initialize(2048);
    KeyPair pair = generator.generateKeyPair();
    JWTUtils issuer =
        new JWTUtils(
            new AuthRSAKeyPairs((RSAPrivateKey) pair.getPrivate(), (RSAPublicKey) pair.getPublic()),
            Clock.systemUTC(),
            15);

    DecodedJWT user = JWT.decode(issuer.generateAccessToken(7L).token());
    DecodedJWT service = JWT.decode(issuer.generateServiceToken("audio-service").token());

    for (DecodedJWT jwt : new DecodedJWT[] {user, service}) {
      assertThat(jwt.getAlgorithm()).isEqualTo(golden.get("algorithm").asString());
      assertThat(jwt.getIssuer()).isEqualTo(golden.get("issuer").asString());
      assertThat(jwt.getIssuedAt()).isNotNull();
      assertThat(jwt.getExpiresAt()).isNotNull();
      assertThat(jwt.getClaim(golden.get("idClaim").asString()).isMissing()).isFalse();
    }
    assertThat(user.getSubject()).isEqualTo(golden.get("userSubject").asString());
    assertThat(user.getClaim("id").asString()).isEqualTo("7");
    assertThat(service.getSubject()).isEqualTo(golden.get("serviceSubject").asString());
    assertThat(service.getClaim("id").asString()).isEqualTo("audio-service");
  }

  private static RSAPublicKey publicKey(String pem) throws Exception {
    String base64 =
        pem.replace("-----BEGIN PUBLIC KEY-----", "")
            .replace("-----END PUBLIC KEY-----", "")
            .replaceAll("\\s", "");
    byte[] der = Base64.getDecoder().decode(base64);
    return (RSAPublicKey) KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(der));
  }
}
