package org.hib6498.audio_streaming.upload;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

class AudioUploadLimitsTest {

  private static AudioUploadLimits bind(Map<String, String> properties) {
    return new Binder(new MapConfigurationPropertySource(properties))
        .bindOrCreate("uploads.audio", AudioUploadLimits.class);
  }

  @Test
  void a_signed_upload_link_works_for_twenty_minutes_unless_configured() {
    assertThat(bind(Map.of()).uploadValidity()).isEqualTo(Duration.ofMinutes(20));
    assertThat(new AudioUploadLimits(1000, List.of("audio/ogg")).uploadValidity())
        .isEqualTo(Duration.ofMinutes(20));
  }

  @Test
  void the_validity_can_be_configured() {
    assertThat(bind(Map.of("uploads.audio.upload-validity", "45m")).uploadValidity())
        .isEqualTo(Duration.ofMinutes(45));
  }

  @Test
  void the_other_limits_keep_their_defaults_when_only_the_validity_is_set() {
    AudioUploadLimits limits = bind(Map.of("uploads.audio.upload-validity", "1h"));

    assertThat(limits.maxSizeBytes()).isEqualTo(209_715_200L);
    assertThat(limits.allowedContentTypes()).contains("audio/mpeg", "audio/ogg");
  }

  @Test
  void a_validity_of_zero_or_less_is_refused_at_start_up() {
    assertThatThrownBy(() -> bind(Map.of("uploads.audio.upload-validity", "0s")))
        .hasRootCauseInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> bind(Map.of("uploads.audio.upload-validity", "-5m")))
        .hasRootCauseInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void a_validity_the_store_cannot_sign_for_is_refused_at_start_up() {
    assertThatThrownBy(() -> bind(Map.of("uploads.audio.upload-validity", "8d")))
        .hasRootCauseInstanceOf(IllegalArgumentException.class);
  }
}
