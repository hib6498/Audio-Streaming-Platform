package org.hib6498.audio_streaming.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

class PublicSearchFlowTest extends AbstractIntegrationTest {
  @Test
  void anyone_can_search_and_no_username_is_returned() {
    seedUser(8201, "vk_hidden", "Velvet Kestrel");
    long trackId = publishTrack(token(8201), "Copper Lanterns");

    ApiClient.Reply suggest = api.get("/search/suggest?q=lantern", null);

    assertThat(suggest.status()).as(suggest.text()).isEqualTo(200);
    JsonNode body = suggest.json();
    assertThat(body.get("tracks").get(0).get("trackId").asLong()).isEqualTo(trackId);
    assertThat(body.get("artists").get(0).get("userId").asLong()).isEqualTo(8201);
    assertThat(suggest.text()).doesNotContain("vk_hidden").doesNotContain("username");
    assertThat(api.get("/search/tracks?q=lantern", null).json().get("totalItems").asInt())
        .isEqualTo(1);
    assertThat(api.get("/search/artists?q=kestrel", null).json().get("totalItems").asInt())
        .isEqualTo(1);
  }

  @Test
  void usernames_are_not_searched() {
    assertThat(api.get("/search/suggest?q=vk_hidden", null).json().get("artists")).isEmpty();
  }

  @Test
  void a_query_that_is_too_short_is_400() {
    assertProblem(api.get("/search/tracks?q=a", null), 400, "MALFORMED_REQUEST");
  }
}
