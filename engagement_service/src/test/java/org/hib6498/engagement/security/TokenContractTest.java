package org.hib6498.engagement.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.auth0.jwt.exceptions.JWTVerificationException;
import com.auth0.jwt.exceptions.TokenExpiredException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.Iterator;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The tokens this service accepts, checked against the golden file in contracts/tokens. The
 * other services' tests read the same file, so a change on either side that the other does not follow
 * fails a test, not production. Rules: contracts/tokens/README.md.
 */
class TokenContractTest {
  private static final Path GOLDEN = Path.of("../contracts/tokens/access-tokens.v1.json");

  private static JsonNode golden;
  private static JWTUtils utils;

  @BeforeAll
  static void load() throws Exception {
    assertThat(GOLDEN).as("run the tests from engagement_service/").exists();
    golden = JsonMapper.builder().build().readTree(Files.readString(GOLDEN));
    utils = new JWTUtils(new AuthRSAPublicKey(publicKey(golden.get("publicKeyPem").asString())));
  }

  @Test
  void a_user_token_is_accepted_and_names_the_user() {
    String token = golden.at("/tokens/validUser/token").asString();

    assertThat(utils.validateTokenAndRetrieveUser(token).userId())
        .isEqualTo(Long.parseLong(golden.at("/tokens/validUser/id").asString()));
  }

  @Test
  void every_other_token_in_the_contract_is_refused() {
    int refused = 0;
    Iterator<Map.Entry<String, JsonNode>> tokens = golden.get("tokens").properties().iterator();
    while (tokens.hasNext()) {
      Map.Entry<String, JsonNode> entry = tokens.next();
      JsonNode token = entry.getValue();
      if ("User".equals(token.get("acceptedAs").asString(null))) continue;

      String value = token.get("token").asString();
      if ("expired".equals(token.get("rejection").asString(null))) {
        assertThatThrownBy(() -> utils.validateTokenAndRetrieveUser(value))
            .as(entry.getKey())
            .isInstanceOf(TokenExpiredException.class);
      } else {
        assertThatThrownBy(() -> utils.validateTokenAndRetrieveUser(value))
            .as(entry.getKey())
            .isInstanceOf(JWTVerificationException.class);
      }
      refused++;
    }
    assertThat(refused).as("the contract has tokens to refuse").isGreaterThanOrEqualTo(5);
  }

  @Test
  void a_service_token_does_not_open_a_user_endpoint() {
    String token = golden.at("/tokens/validService/token").asString();

    assertThatThrownBy(() -> utils.validateTokenAndRetrieveUser(token))
        .isInstanceOf(JWTVerificationException.class);
  }

  @Test
  void the_contract_says_what_this_service_assumes() {
    assertThat(golden.get("algorithm").asString()).isEqualTo("RS256");
    assertThat(golden.get("issuer").asString()).isEqualTo("a-ms");
    assertThat(golden.get("userSubject").asString()).isEqualTo("User");
    assertThat(golden.get("idClaim").asString()).isEqualTo("id");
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
