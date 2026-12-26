package org.hib6498.audio_streaming.store.s3;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;

/** Links are signed for the public address, path style, whatever the internal one is. */
class S3PresignerConfigTest {

  @Test
  void a_signed_link_points_at_the_public_endpoint_in_path_style() {
    assertThat(link("http://garage:3900", false, "http://localhost:3900"))
        .startsWith("http://localhost:3900/music-store/streams/1?")
        .contains("X-Amz-Signature=");
  }

  @Test
  void without_a_public_endpoint_the_link_uses_the_stores_own_address() {
    assertThat(link("http://garage:3900", true, ""))
        .startsWith("http://garage:3900/music-store/streams/1?");
  }

  private static String link(String endpoint, boolean pathStyle, String publicEndpoint) {
    S3Presigner presigner =
        new S3PresignerConfig()
            .s3Presigner(
                StaticCredentialsProvider.create(AwsBasicCredentials.create("GKtest", "secret")),
                () -> Region.of("garage"),
                endpoint,
                pathStyle,
                publicEndpoint);
    return presigner
        .presignGetObject(
            GetObjectPresignRequest.builder()
                .getObjectRequest(
                    GetObjectRequest.builder().bucket("music-store").key("streams/1").build())
                .signatureDuration(Duration.ofMinutes(5))
                .build())
        .url()
        .toString();
  }
}
