package org.hib6498.engagement;

import org.hib6498.common.config.CorrelationIdFilter;
import org.hib6498.common.config.CorsConfig;
import org.hib6498.common.config.JacksonConfig;
import org.hib6498.common.security.ApiSecurityErrorHandler;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;
import org.springframework.context.annotation.Import;

// tokens are the only way in, so no default user with a generated password is wanted
@SpringBootApplication(exclude = {UserDetailsServiceAutoConfiguration.class})
@ConfigurationPropertiesScan
// picked one by one: scanning the whole common module would also start the outbox and rate limiter
@Import({
  ApiSecurityErrorHandler.class,
  CorrelationIdFilter.class,
  CorsConfig.class,
  JacksonConfig.class
})
public class EngagementApplication {

  public static void main(String[] args) {
    SpringApplication.run(EngagementApplication.class, args);
  }
}
