package org.hib6498.audio_streaming.security;

import java.security.interfaces.RSAPublicKey;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The key tokens are signed with ({@code rsa.public-key}), and any others still to be accepted
 * ({@code rsa.additional-public-keys}): during a key change, the new key before auth_service starts
 * signing with it, and the old one until its tokens have expired.
 */
@ConfigurationProperties(prefix = "rsa")
public record AuthRSAPublicKey(
    RSAPublicKey publicKey, @DefaultValue List<RSAPublicKey> additionalPublicKeys) {

  @ConstructorBinding
  public AuthRSAPublicKey {}

  public AuthRSAPublicKey(RSAPublicKey publicKey) {
    this(publicKey, List.of());
  }
}
