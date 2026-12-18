package org.hib6498.audio_streaming.store.s3;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;

/** Links are signed for the public address, path style, whatever the internal one is (D-094). */
class PublicEndpointPresignerTest {

  @Test
  void a_signed_link_points_at_the_public_endpoint_in_path_style() {
    S3Presigner presigner =
        new PublicEndpointPresigner()
            .s3Presigner(
                StaticCredentialsProvider.create(AwsBasicCredentials.create("GKtest", "secret")),
                () -> Region.of("garage"),
                URI.create("http://localhost:3900"));

    String url =
        presigner
            .presignGetObject(
                GetObjectPresignRequest.builder()
                    .getObjectRequest(
                        GetObjectRequest.builder().bucket("music-store").key("streams/1").build())
                    .signatureDuration(Duration.ofMinutes(5))
                    .build())
            .url()
            .toString();

    assertThat(url).startsWith("http://localhost:3900/music-store/streams/1?");
    assertThat(url).contains("X-Amz-Signature=");
  }
}
