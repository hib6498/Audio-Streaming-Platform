package org.hib6498.audio_streaming.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.util.Date;
import java.util.Map;
import org.hib6498.audio_streaming.integration.ApiClient.Reply;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Authentication, default-deny and the ownership of uploads, end to end. */
class SecurityFlowTest extends AbstractIntegrationTest {
  private static final long ADA = 7001;
  private static final long BO = 7002;

  private String ada;
  private String bo;

  @BeforeEach
  void signIn() {
    seedUser(ADA, "ada_sec", "Ada Sec");
    seedUser(BO, "bo_sec", "Bo Sec");
    ada = token(ADA);
    bo = token(BO);
  }

  @Test
  void public_pages_work_without_a_token() {
    for (String path : new String[] {"/tracks", "/artists", "/playlists"}) {
      assertThat(api.get(path, null).status()).as(path).isEqualTo(200);
    }
  }

  @Test
  void everything_else_needs_a_token() {
    assertProblem(api.get("/me/tracks", null), 401, "UNAUTHENTICATED");
    assertProblem(startUpload(null, "x", 10), 401, "UNAUTHENTICATED");
    assertProblem(api.delete("/tracks/1", null), 401, "UNAUTHENTICATED");
    assertProblem(api.get("/uploads/1", null), 401, "UNAUTHENTICATED");
  }

  @Test
  void a_bad_token_is_refused_even_on_a_public_page() {
    assertProblem(api.get("/tracks", "not.a.jwt"), 401, "TOKEN_INVALID");
    assertProblem(api.get("/me/tracks", "not.a.jwt"), 401, "TOKEN_INVALID");
  }

  @Test
  void an_expired_token_says_so() {
    assertProblem(api.get("/me/tracks", expiredToken(ADA)), 401, "TOKEN_EXPIRED");
    assertProblem(api.get("/tracks", expiredToken(ADA)), 401, "TOKEN_EXPIRED");
  }

  @Test
  void a_token_signed_by_somebody_else_is_refused() throws Exception {
    KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
    generator.initialize(2048);
    KeyPair stranger = generator.generateKeyPair();
    String forged =
        JWT.create()
            .withSubject("User")
            .withIssuer("a-ms")
            .withClaim("id", String.valueOf(ADA))
            .withExpiresAt(new Date(System.currentTimeMillis() + 600_000))
            .sign(
                Algorithm.RSA256(
                    (RSAPublicKey) stranger.getPublic(), (RSAPrivateKey) stranger.getPrivate()));

    assertProblem(api.get("/me/tracks", forged), 401, "TOKEN_INVALID");
  }

  @Test
  void an_upload_belongs_to_the_user_who_started_it() {
    Reply created = startUpload(ada, "Private", 100);
    long uploadId = created.json().get("uploadId").asLong();

    assertThat(api.get("/uploads/" + uploadId, ada).status()).isEqualTo(200);
    assertProblem(api.get("/uploads/" + uploadId, bo), 404, "UPLOAD_NOT_FOUND");
    assertProblem(api.postEmpty("/uploads/" + uploadId + "/complete", bo), 404, "UPLOAD_NOT_FOUND");
    assertProblem(api.get("/uploads/987654321", ada), 404, "UPLOAD_NOT_FOUND");
  }

  @Test
  void bad_upload_requests_get_field_errors_and_bad_paging_is_a_400() {
    // Stage 1: the shape of the body is wrong.
    Reply invalid =
        api.postJson(
            "/uploads", ada, Map.of("title", "  ", "contentType", "audio/mpeg", "sizeBytes", 0));
    assertProblem(invalid, 422, "VALIDATION_FAILED");
    assertThat(invalid.json().get("errors").findValuesAsString("field"))
        .contains("title", "sizeBytes");

    // Stage 2: the body is well formed, but the service refuses the content type.
    Reply wrongType =
        api.postJson(
            "/uploads", ada, Map.of("title", "Clip", "contentType", "video/mp4", "sizeBytes", 10));
    assertProblem(wrongType, 422, "VALIDATION_FAILED");
    assertThat(wrongType.json().get("errors").findValuesAsString("field")).contains("contentType");

    assertProblem(api.postJson("/uploads", ada, "{ \"title\": "), 400, "MALFORMED_REQUEST");
    assertProblem(api.get("/tracks?page=-1", null), 400, "MALFORMED_REQUEST");
    assertProblem(api.get("/tracks?size=abc", null), 400, "MALFORMED_REQUEST");
    assertProblem(api.get("/me/tracks?status=BOGUS", ada), 400, "MALFORMED_REQUEST");
    assertThat(api.get("/tracks?size=500", null).json().get("size").asInt()).isEqualTo(100);
    assertProblem(api.get("/does-not-exist", ada), 404, "NOT_FOUND");
  }
}
