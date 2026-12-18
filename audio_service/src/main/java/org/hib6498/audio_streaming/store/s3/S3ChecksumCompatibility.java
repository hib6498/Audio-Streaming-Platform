package org.hib6498.audio_streaming.store.s3;

import io.awspring.cloud.autoconfigure.s3.S3ClientCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.core.checksums.RequestChecksumCalculation;
import software.amazon.awssdk.core.checksums.ResponseChecksumValidation;

/**
 * Since AWS SDK 2.30 the S3 client adds a CRC32 checksum to every upload and sends the body in
 * the {@code aws-chunked} format with a trailer. S3-compatible stores such as Garage do not
 * understand that and answer "Invalid payload signature". Asking for checksums only where S3
 * requires them restores the plain signed upload that those stores accept, and real S3 is fine
 * with it too.
 */
@Configuration
class S3ChecksumCompatibility {

  @Bean
  S3ClientCustomizer whenRequiredChecksums() {
    return builder ->
        builder
            .requestChecksumCalculation(RequestChecksumCalculation.WHEN_REQUIRED)
            .responseChecksumValidation(ResponseChecksumValidation.WHEN_REQUIRED);
  }
}
