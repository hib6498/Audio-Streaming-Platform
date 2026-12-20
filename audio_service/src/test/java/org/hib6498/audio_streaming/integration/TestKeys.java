package org.hib6498.audio_streaming.integration;

import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;

/**
 * A throwaway RSA key pair: signs the tokens the tests send, and the app trusts its public half.
 */
public final class TestKeys {
  private final RSAPublicKey publicKey;
  private final RSAPrivateKey privateKey;
  private final Path publicKeyFile;

  private TestKeys(KeyPair pair, Path publicKeyFile) {
    this.publicKey = (RSAPublicKey) pair.getPublic();
    this.privateKey = (RSAPrivateKey) pair.getPrivate();
    this.publicKeyFile = publicKeyFile;
  }

  public static TestKeys generate() {
    try {
      KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
      generator.initialize(2048);
      KeyPair pair = generator.generateKeyPair();
      Path dir = Files.createTempDirectory("audio-it-keys");
      Path file = dir.resolve("public.pem");
      Files.writeString(
          file, pem("PUBLIC KEY", pair.getPublic().getEncoded()), StandardCharsets.US_ASCII);
      return new TestKeys(pair, file);
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /** The value for {@code rsa.public-key}. */
  public String publicKeyLocation() {
    return publicKeyFile.toUri().toString();
  }

  /** A user token like the ones auth_service issues. */
  public String userToken(long userId, Instant expiresAt) {
    return JWT.create()
        .withSubject("User")
        .withIssuer("a-ms")
        .withClaim("id", String.valueOf(userId))
        .withIssuedAt(Date.from(Instant.now().minusSeconds(5)))
        .withExpiresAt(Date.from(expiresAt))
        .sign(Algorithm.RSA256(publicKey, privateKey));
  }

  private static String pem(String type, byte[] der) {
    String body =
        Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.US_ASCII)).encodeToString(der);
    return "-----BEGIN " + type + "-----\n" + body + "\n-----END " + type + "-----\n";
  }
}
