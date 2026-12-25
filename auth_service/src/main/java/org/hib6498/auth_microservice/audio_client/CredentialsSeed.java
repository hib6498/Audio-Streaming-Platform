package org.hib6498.auth_microservice.audio_client;

import jakarta.annotation.PostConstruct;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Makes sure the audio service's login exists and matches the configured secret. The secret comes
 * from configuration ({@code AUDIO_SERVICE_CLIENT_SECRET}, the same value audio_service has as
 * {@code CLIENT_SECRET}); there is no built-in default, and the application does not start without
 * a long enough one, because a default secret is a secret everybody who has read the source knows.
 *
 * <p>Only the hash is stored. A stored login that already matches is left untouched, so a restart
 * does not rewrite the row; a login that does not match (the secret was rotated) is replaced.
 * Rotate by changing the value on both services and restarting them.
 */
@Slf4j
@Component
public class CredentialsSeed {
  static final int MIN_SECRET_LENGTH = 32;

  private final ServiceRepository serviceRepository;
  private final PasswordEncoder passwordEncoder;
  private final String clientId;
  private final String secret;

  public CredentialsSeed(
      ServiceRepository serviceRepository,
      PasswordEncoder passwordEncoder,
      @Value("${AUDIO_SERVICE_CLIENT_ID:audio-service}") String clientId,
      @Value("${AUDIO_SERVICE_CLIENT_SECRET}") String secret) {
    if (clientId == null || clientId.isBlank()) {
      throw new IllegalStateException("AUDIO_SERVICE_CLIENT_ID must not be blank.");
    }
    if (secret == null || secret.length() < MIN_SECRET_LENGTH) {
      // The message never contains the value itself.
      throw new IllegalStateException(
          "AUDIO_SERVICE_CLIENT_SECRET must be set to at least "
              + MIN_SECRET_LENGTH
              + " characters. Generate one with: openssl rand -base64 32");
    }
    this.serviceRepository = serviceRepository;
    this.passwordEncoder = passwordEncoder;
    this.clientId = clientId;
    this.secret = secret;
  }

  @PostConstruct
  void registerAudioService() {
    Optional<Service> stored = serviceRepository.findByClientId(clientId);
    if (stored.isPresent() && passwordEncoder.matches(secret, stored.get().getSecret())) {
      return;
    }
    serviceRepository.save(
        new Service().setClientId(clientId).setSecret(passwordEncoder.encode(secret)));
    log.info(
        "Service login {} {}",
        clientId,
        stored.isPresent() ? "updated to the configured secret" : "created");
  }
}
