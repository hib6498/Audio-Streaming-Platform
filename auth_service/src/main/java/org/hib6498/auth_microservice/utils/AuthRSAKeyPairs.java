package org.hib6498.auth_microservice.utils;

import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The key pair tokens are signed with, and any other public keys still to be accepted ({@code
 * rsa.additional-public-keys}) while a key is being replaced: the old key until the tokens it
 * signed have expired.
 */
@ConfigurationProperties(prefix = "rsa")
public record AuthRSAKeyPairs(
    RSAPrivateKey privateKey,
    RSAPublicKey publicKey,
    @DefaultValue List<RSAPublicKey> additionalPublicKeys) {

  @ConstructorBinding
  public AuthRSAKeyPairs {}

  public AuthRSAKeyPairs(RSAPrivateKey privateKey, RSAPublicKey publicKey) {
    this(privateKey, publicKey, List.of());
  }
}
