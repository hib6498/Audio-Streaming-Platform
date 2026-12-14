package archfixture.store.s3;

import software.amazon.awssdk.services.s3.S3Client;

/** The storage adapter may know the AWS SDK. */
public class S3Adapter {
  S3Client client;
}
