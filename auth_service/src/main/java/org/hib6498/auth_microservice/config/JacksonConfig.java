package org.hib6498.auth_microservice.config;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.Date;
import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.cfg.DateTimeFeature;
import tools.jackson.databind.module.SimpleModule;
import tools.jackson.databind.ser.std.StdSerializer;

/** times are ISO-8601 in UTC, never numbers; unknown request fields are ignored. */
@Configuration
public class JacksonConfig {

  @Bean
  public JsonMapperBuilderCustomizer apiJsonCustomizer() {
    return builder ->
        builder
            .disable(DateTimeFeature.WRITE_DATES_AS_TIMESTAMPS)
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .addModule(new SimpleModule().addSerializer(Date.class, new IsoUtcDateSerializer()));
  }

  /** java.util.Date and java.sql.Timestamp (the entities still use Timestamp) as ISO UTC. */
  static final class IsoUtcDateSerializer extends StdSerializer<Date> {
    IsoUtcDateSerializer() {
      super(Date.class);
    }

    @Override
    public void serialize(Date value, JsonGenerator gen, SerializationContext context) {
      Instant instant =
          value instanceof Timestamp timestamp
              ? timestamp.toInstant()
              : Instant.ofEpochMilli(value.getTime());
      gen.writeString(DateTimeFormatter.ISO_INSTANT.format(instant));
    }
  }
}
