package org.hib6498.audio_streaming.track;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import java.time.Duration;
import org.hib6498.audio_streaming.api.ApiPaths;
import org.hib6498.audio_streaming.store.ObjectStorage;
import org.hib6498.audio_streaming.user.UserService;
import org.junit.jupiter.api.Test;

/** The stream-link lifetime is configuration, and a nonsense value stops the start-up. */
class StreamLinkValidityTest {

  private static TrackQueryService serviceWith(Duration validity) {
    return new TrackQueryService(
        mock(TrackRepository.class),
        mock(TrackUserRepository.class),
        mock(ObjectStorage.class),
        new TrackResponseMapper(new ApiPaths("/api/v1")),
        mock(UserService.class),
        validity);
  }

  @Test
  void a_usual_lifetime_is_accepted() {
    serviceWith(Duration.ofMinutes(5));
    serviceWith(Duration.ofDays(7));
  }

  @Test
  void zero_and_negative_lifetimes_are_refused() {
    assertThatThrownBy(() -> serviceWith(Duration.ZERO))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("tracks.stream-link-validity");
    assertThatThrownBy(() -> serviceWith(Duration.ofMinutes(-1)))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void more_than_a_week_is_refused_because_the_store_cannot_sign_for_it() {
    assertThatThrownBy(() -> serviceWith(Duration.ofDays(8)))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
