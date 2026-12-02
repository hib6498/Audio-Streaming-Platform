package org.hib6498.audio_streaming.configs;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ClockConfig {

  /** Injected wherever "now" matters, so tests can fix the time. */
  @Bean
  public Clock clock() {
    return Clock.systemUTC();
  }
}
