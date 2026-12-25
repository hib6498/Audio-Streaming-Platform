package org.hib6498.auth_microservice.integration;

import java.io.IOException;
import java.time.Duration;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

/**
 * The same S3-compatible store the project runs on in development (Garage, same image and config as
 * docker-compose.yml), so tests meet the real behaviour of presigned URLs.
 */
public class GarageContainer extends GenericContainer<GarageContainer> {
  public static final String ACCESS_KEY = "GK0123456789abcdef01234567";
  public static final String SECRET_KEY =
      "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";
  public static final String REGION = "garage";

  private static final int S3_PORT = 3900;
  private static final int ADMIN_PORT = 3903;

  public GarageContainer() {
    super(DockerImageName.parse("dxflrs/garage:v2.3.0"));
    withExposedPorts(S3_PORT, ADMIN_PORT);
    withEnv("GARAGE_DEFAULT_ACCESS_KEY", ACCESS_KEY);
    withEnv("GARAGE_DEFAULT_SECRET_KEY", SECRET_KEY);
    withEnv("GARAGE_DEFAULT_BUCKET", "my-bucket");
    withCopyFileToContainer(
        MountableFile.forClasspathResource("garage-test.toml"), "/etc/garage.toml");
    withCommand("/garage", "server", "--single-node", "--default-bucket");
    // The image has no shell, so wait on the admin API's health check instead of a port probe.
    waitingFor(
        Wait.forHttp("/health")
            .forPort(ADMIN_PORT)
            .forStatusCode(200)
            .withStartupTimeout(Duration.ofSeconds(120)));
  }

  public String s3Endpoint() {
    return "http://" + getHost() + ":" + getMappedPort(S3_PORT);
  }

  /** Creates a bucket and lets the test key use it, like step 5 of the README. */
  public void createBucket(String bucket) {
    retry(() -> garage("bucket", "create", bucket));
    retry(() ->
        garage("bucket", "allow", "--read", "--write", "--owner", bucket, "--key", ACCESS_KEY));
  }

  private void garage(String... args) throws IOException, InterruptedException {
    String[] command = new String[args.length + 1];
    command[0] = "/garage";
    System.arraycopy(args, 0, command, 1, args.length);
    ExecResult result = execInContainer(command);
    if (result.getExitCode() != 0) {
      throw new IllegalStateException(
          "garage " + String.join(" ", args) + " failed: " + result.getStderr());
    }
  }

  private interface Step {
    void run() throws Exception;
  }

  /** The cluster layout can take a few seconds to settle after startup. */
  private static void retry(Step step) {
    Exception last = null;
    for (int attempt = 0; attempt < 40; attempt++) {
      try {
        step.run();
        return;
      } catch (Exception e) {
        last = e;
        try {
          Thread.sleep(1000);
        } catch (InterruptedException interrupted) {
          Thread.currentThread().interrupt();
          throw new IllegalStateException(interrupted);
        }
      }
    }
    throw new IllegalStateException("Garage did not become ready", last);
  }
}
