package com.akash.auth_microservice.audio_client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/** The audio service's login comes from configuration: never a built-in secret. */
class CredentialsSeedTest {
  private static final String SECRET = "0123456789abcdef0123456789abcdef";

  private final ServiceRepository repository = mock(ServiceRepository.class);
  private final PasswordEncoder encoder = new BCryptPasswordEncoder(4);

  private CredentialsSeed seed(String clientId, String secret) {
    return new CredentialsSeed(repository, encoder, clientId, secret);
  }

  @Test
  void a_missing_login_is_created_with_a_hash_of_the_configured_secret() {
    when(repository.findByClientId("audio-service")).thenReturn(Optional.empty());

    seed("audio-service", SECRET).registerAudioService();

    ArgumentCaptor<Service> saved = ArgumentCaptor.forClass(Service.class);
    verify(repository).save(saved.capture());
    assertThat(saved.getValue().getClientId()).isEqualTo("audio-service");
    assertThat(saved.getValue().getSecret()).isNotEqualTo(SECRET);
    assertThat(encoder.matches(SECRET, saved.getValue().getSecret())).isTrue();
  }

  @Test
  void a_login_that_already_matches_is_left_alone_so_a_restart_writes_nothing() {
    when(repository.findByClientId("audio-service"))
        .thenReturn(
            Optional.of(
                new Service().setClientId("audio-service").setSecret(encoder.encode(SECRET))));

    seed("audio-service", SECRET).registerAudioService();

    verify(repository, never()).save(any());
  }

  @Test
  void a_login_with_an_old_secret_is_replaced_when_the_secret_is_rotated() {
    when(repository.findByClientId("audio-service"))
        .thenReturn(
            Optional.of(
                new Service()
                    .setClientId("audio-service")
                    .setSecret(encoder.encode("the-old-secret-that-was-in-the-source-code"))));

    seed("audio-service", SECRET).registerAudioService();

    ArgumentCaptor<Service> saved = ArgumentCaptor.forClass(Service.class);
    verify(repository).save(saved.capture());
    assertThat(encoder.matches(SECRET, saved.getValue().getSecret())).isTrue();
  }

  @Test
  void the_client_id_is_configurable() {
    when(repository.findByClientId("billing")).thenReturn(Optional.empty());

    seed("billing", SECRET).registerAudioService();

    ArgumentCaptor<Service> saved = ArgumentCaptor.forClass(Service.class);
    verify(repository).save(saved.capture());
    assertThat(saved.getValue().getClientId()).isEqualTo("billing");
  }

  @Test
  void without_a_long_enough_secret_the_application_does_not_start() {
    for (String weak : new String[] {null, "", "   ", "short", "x".repeat(31)}) {
      assertThatThrownBy(() -> seed("audio-service", weak))
          .isInstanceOf(IllegalStateException.class)
          .hasMessageContaining("AUDIO_SERVICE_CLIENT_SECRET")
          .hasMessageContaining("32");
    }
  }

  @Test
  void the_complaint_about_a_weak_secret_never_repeats_it() {
    assertThatThrownBy(() -> seed("audio-service", "hunter2"))
        .hasMessageNotContaining("hunter2");
  }

  @Test
  void a_blank_client_id_is_refused() {
    assertThatThrownBy(() -> seed(" ", SECRET)).isInstanceOf(IllegalStateException.class);
  }

  @Test
  void the_source_of_the_application_contains_no_built_in_secret() throws Exception {
    // the secret that used to be written into this class must never come back
    String source =
        java.nio.file.Files.readString(
            java.nio.file.Path.of(
                "src/main/java/com/akash/auth_microservice/audio_client/CredentialsSeed.java"));
    assertThat(source).doesNotContain("WxHdcuRXtW");
  }
}
