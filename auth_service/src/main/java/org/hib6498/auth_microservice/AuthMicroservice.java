package org.hib6498.auth_microservice;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.AutoConfigurationPackage;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.boot.security.autoconfigure.SecurityAutoConfiguration;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication(
    exclude = {SecurityAutoConfiguration.class},
    scanBasePackages = {"org.hib6498.auth_microservice", "org.hib6498.common"})
// entities and repositories are not found by component scanning: the shared outbox needs naming
@AutoConfigurationPackage(basePackages = {"org.hib6498.auth_microservice", "org.hib6498.common"})
@ConfigurationPropertiesScan
@EnableScheduling
public class AuthMicroservice {

  public static void main(String[] args) {
    SpringApplication.run(AuthMicroservice.class, args);
  }
}
