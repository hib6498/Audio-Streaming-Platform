package org.hib6498.audio_streaming.configs;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Date;
import java.util.TimeZone;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;

/**
 * times are ISO-8601 strings in UTC (trailing Z), never numbers, whatever the
 * server's time zone. Builds the mapper the way Spring Boot does, with
 * our customizer applied.
 */
class JsonFormatTest {

    public record Sample(String name, Instant at) {}

    private final ObjectMapper mapper = buildMapper();

    private static ObjectMapper buildMapper() {
        Jackson2ObjectMapperBuilder builder = Jackson2ObjectMapperBuilder.json();
        new JacksonConfig().apiJsonCustomizer().customize(builder);
        return builder.build();
    }

    @Test
    void an_instant_is_an_iso_string_in_utc() throws Exception {
        assertThat(mapper.writeValueAsString(Instant.parse("2026-12-01T10:15:30Z")))
                .isEqualTo("\"2026-12-01T10:15:30Z\"");
    }

    @Test
    void a_sql_timestamp_is_an_iso_string_in_utc_not_a_number() throws Exception {
        Timestamp timestamp = Timestamp.from(Instant.parse("2026-12-01T10:15:30.123Z"));

        assertThat(mapper.writeValueAsString(timestamp)).isEqualTo("\"2026-12-01T10:15:30.123Z\"");
    }

    @Test
    void a_java_util_date_is_an_iso_string_in_utc() throws Exception {
        Date date = Date.from(Instant.parse("2026-12-01T10:15:30Z"));

        assertThat(mapper.writeValueAsString(date)).isEqualTo("\"2026-12-01T10:15:30Z\"");
    }

    @Test
    void the_servers_time_zone_does_not_change_the_output() throws Exception {
        TimeZone original = TimeZone.getDefault();
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Kolkata"));
            Timestamp timestamp = Timestamp.from(Instant.parse("2026-12-01T10:15:30Z"));

            assertThat(mapper.writeValueAsString(timestamp)).isEqualTo("\"2026-12-01T10:15:30Z\"");
            assertThat(mapper.writeValueAsString(Instant.parse("2026-12-01T10:15:30Z")))
                    .isEqualTo("\"2026-12-01T10:15:30Z\"");
        } finally {
            TimeZone.setDefault(original);
        }
    }

    @Test
    void null_fields_are_written_as_null_not_omitted() throws Exception {
        assertThat(mapper.writeValueAsString(new Sample(null, null)))
                .isEqualTo("{\"name\":null,\"at\":null}");
    }

    @Test
    void unknown_request_fields_are_ignored() throws Exception {
        Sample sample = mapper.readValue("{\"name\":\"x\",\"extra\":1}", Sample.class);

        assertThat(sample.name()).isEqualTo("x");
    }

    @Test
    void an_iso_string_is_read_back_as_an_instant() throws Exception {
        Sample sample = mapper.readValue("{\"at\":\"2026-12-01T10:15:30Z\"}", Sample.class);

        assertThat(sample.at()).isEqualTo(Instant.parse("2026-12-01T10:15:30Z"));
    }
}
