package archfixture.b;

import software.amazon.awssdk.services.s3.S3Client;

/** Breaks the rule that only store.s3 knows the AWS SDK. */
public class AwsUser {
  S3Client client;
}
