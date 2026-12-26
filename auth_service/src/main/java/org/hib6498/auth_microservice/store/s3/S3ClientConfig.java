package org.hib6498.auth_microservice.store.s3;

import java.net.URI;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.checksums.RequestChecksumCalculation;
import software.amazon.awssdk.core.checksums.ResponseChecksumValidation;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.regions.providers.AwsRegionProvider;
import software.amazon.awssdk.regions.providers.DefaultAwsRegionProviderChain;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3ClientBuilder;
import software.amazon.awssdk.services.s3.S3Configuration;

/**
 * The S3 client, built from the AWS SDK directly. The property names are the Spring Cloud AWS ones
 * that existing deployments already set. Anything left out falls back to the SDK's own lookup
 * (environment, profile, instance role).
 */
@Configuration
class S3ClientConfig {

  @Bean
  AwsCredentialsProvider awsCredentialsProvider(
      @Value("${spring.cloud.aws.credentials.access-key:}") String accessKey,
      @Value("${spring.cloud.aws.credentials.secret-key:}") String secretKey) {
    if (accessKey.isBlank() || secretKey.isBlank()) {
      return DefaultCredentialsProvider.builder().build();
    }
    return StaticCredentialsProvider.create(AwsBasicCredentials.create(accessKey, secretKey));
  }

  @Bean
  AwsRegionProvider awsRegionProvider(@Value("${spring.cloud.aws.region.static:}") String region) {
    if (region.isBlank()) return new DefaultAwsRegionProviderChain();
    return () -> Region.of(region);
  }

  /*
   * Since AWS SDK 2.30 the client adds a CRC32 checksum to every upload and sends the body in the
   * aws-chunked format with a trailer. S3-compatible stores such as Garage do not understand that
   * and answer "Invalid payload signature". Asking for checksums only where S3 requires them
   * restores the plain signed upload that those stores accept, and real S3 is fine with it too.
   */
  @Bean
  S3Client s3Client(
      AwsCredentialsProvider credentials,
      AwsRegionProvider region,
      @Value("${spring.cloud.aws.s3.endpoint:}") String endpoint,
      @Value("${spring.cloud.aws.s3.path-style-access-enabled:false}") boolean pathStyle) {
    S3ClientBuilder builder =
        S3Client.builder()
            .region(region.getRegion())
            .credentialsProvider(credentials)
            .requestChecksumCalculation(RequestChecksumCalculation.WHEN_REQUIRED)
            .responseChecksumValidation(ResponseChecksumValidation.WHEN_REQUIRED)
            .serviceConfiguration(
                S3Configuration.builder().pathStyleAccessEnabled(pathStyle).build());
    if (!endpoint.isBlank()) builder.endpointOverride(URI.create(endpoint));
    return builder.build();
  }
}
