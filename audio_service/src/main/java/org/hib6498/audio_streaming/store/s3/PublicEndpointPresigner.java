package org.hib6498.audio_streaming.store.s3;

import java.net.URI;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.regions.providers.AwsRegionProvider;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

/**
 * Signed links must point at an address the <em>client</em> can reach. When the service runs next
 * to the store in a container network, the store's own address ({@code
 * spring.cloud.aws.s3.endpoint}, for example {@code http://garage:3900}) means nothing to a
 * browser. Set {@code s3.public-endpoint} (for example {@code http://localhost:3900}, or the
 * store's public URL) and links are signed for that address, while the service itself keeps using
 * the internal one (D-094).
 *
 * <p>Without the property nothing changes: Spring Cloud AWS builds the presigner from the one
 * endpoint, as before. The signature covers the host, so a link cannot simply be rewritten after
 * signing; it has to be signed for the address the client will use.
 */
@Configuration
@ConditionalOnProperty("s3.public-endpoint")
class PublicEndpointPresigner {

  @Bean
  S3Presigner s3Presigner(
      AwsCredentialsProvider credentials,
      AwsRegionProvider region,
      @Value("${s3.public-endpoint}") URI publicEndpoint) {
    return S3Presigner.builder()
        .endpointOverride(publicEndpoint)
        .region(region.getRegion())
        .credentialsProvider(credentials)
        .serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(true).build())
        .build();
  }
}
