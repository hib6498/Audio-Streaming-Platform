package org.hib6498.auth_microservice.config;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.ser.std.StdSerializer;
import java.io.IOException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.Date;
import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** times are ISO-8601 in UTC, never numbers; unknown request fields are ignored. */
@Configuration
public class JacksonConfig {

  @Bean
  public Jackson2ObjectMapperBuilderCustomizer apiJsonCustomizer() {
    return builder ->
        builder
            .featuresToDisable(
                SerializationFeature.WRITE_DATES_AS_TIMESTAMPS,
                DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .serializerByType(Date.class, new IsoUtcDateSerializer());
  }

  /** java.util.Date and java.sql.Timestamp (the entities still use Timestamp) as ISO UTC. */
  static final class IsoUtcDateSerializer extends StdSerializer<Date> {
    IsoUtcDateSerializer() {
      super(Date.class);
    }

    @Override
    public void serialize(Date value, JsonGenerator gen, SerializerProvider provider)
        throws IOException {
      Instant instant =
          value instanceof Timestamp timestamp
              ? timestamp.toInstant()
              : Instant.ofEpochMilli(value.getTime());
      gen.writeString(DateTimeFormatter.ISO_INSTANT.format(instant));
    }
  }
}
