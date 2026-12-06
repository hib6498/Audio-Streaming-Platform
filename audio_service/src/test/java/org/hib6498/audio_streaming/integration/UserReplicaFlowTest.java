package org.hib6498.audio_streaming.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Duration;
import org.junit.jupiter.api.Test;

/** The user replica: events from auth_service on the user queue become rows and show in the API. */
class UserReplicaFlowTest extends AbstractIntegrationTest {
  private static final long CY = 6001;

  @Test
  void a_user_event_creates_and_then_updates_the_replica() {
    seedUser(CY, "cy_replica", "Cy Original");

    assertThat(userInfoRepository.findById(CY))
        .hasValueSatisfying(
            user -> {
              assertThat(user.getUsername()).isEqualTo("cy_replica");
              assertThat(user.getDisplayName()).isEqualTo("Cy Original");
            });

    // not an artist until a track is published
    assertThat(artistNames()).doesNotContain("Cy Original");
    publishTrack(token(CY), "Cy's first");
    assertThat(artistNames()).contains("Cy Original");

    // a profile change on the auth side reaches the public pages
    publishUserEvent(CY, "cy_replica", "Cy Renamed");
    await()
        .atMost(Duration.ofSeconds(15))
        .until(() -> artistNames().contains("Cy Renamed"));
    assertThat(artistNames()).doesNotContain("Cy Original");
    assertThat(userInfoRepository.findById(CY).orElseThrow().getUsername())
        .as("the username never changes")
        .isEqualTo("cy_replica");
  }

  private java.util.List<String> artistNames() {
    JsonNode artists = api.get("/artists?size=100", null).json();
    return artists.get("items").findValuesAsText("displayName");
  }
}
