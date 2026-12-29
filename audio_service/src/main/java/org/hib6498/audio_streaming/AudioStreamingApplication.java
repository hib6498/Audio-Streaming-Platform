package org.hib6498.audio_streaming;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.AutoConfigurationPackage;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication(scanBasePackages = {"org.hib6498.audio_streaming", "org.hib6498.common"})
// entities and repositories are not found by component scanning: the shared outbox needs naming
@AutoConfigurationPackage(basePackages = {"org.hib6498.audio_streaming", "org.hib6498.common"})
@ConfigurationPropertiesScan
@EnableScheduling // the outbox relay
public class AudioStreamingApplication {

  public static void main(String[] args) {
    SpringApplication.run(AudioStreamingApplication.class, args);
  }
}
