package org.hib6498.audio_streaming.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;

/** Every write must show in the next public read, although those reads are cached. */
@TestPropertySource(properties = "cache.enabled=true")
@DirtiesContext
class CachedReadsFlowTest extends AbstractIntegrationTest {
  private static final long CARA = 9301L;

  @Autowired MeterRegistry meters;

  private String cara;

  @BeforeEach
  void signIn() {
    seedUser(CARA, "cara_cache", "Cara Cache");
    cara = token(CARA);
  }

  @Test
  void a_repeated_read_comes_from_the_cache() {
    publishTrack(cara, "Read twice");
    String path = "/users/" + CARA + "/tracks";

    // retried: the publish may still be invalidating in the background
    await()
        .atMost(Duration.ofSeconds(10))
        .untilAsserted(
            () -> {
              String first = api.get(path, null).text();
              double hits = hits("user-tracks");
              assertThat(api.get(path, null).text()).isEqualTo(first);
              assertThat(hits("user-tracks")).isEqualTo(hits + 1);
            });
  }

  @Test
  void publishing_renaming_and_deleting_a_track_show_at_once() {
    String word = "w" + UUID.randomUUID().toString().substring(0, 8);
    String search = "/search/tracks?q=" + word;
    String own = "/users/" + CARA + "/tracks?size=100";
    assertThat(titles(search)).isEmpty();
    assertThat(titles(own)).doesNotContain(word);

    long trackId = publishTrack(cara, word);
    // the worker's result is handled in the background
    await().atMost(Duration.ofSeconds(10)).until(() -> titles(search).contains(word));
    assertThat(titles(own)).contains(word);

    api.patchJson("/tracks/" + trackId, cara, Map.of("title", word + " again"));
    assertThat(titles(search)).containsExactly(word + " again");

    api.delete("/tracks/" + trackId, cara);
    assertThat(titles(search)).isEmpty();
    assertThat(titles(own)).doesNotContain(word + " again");
  }

  @Test
  void every_change_to_a_playlist_shows_at_once() {
    long trackId = publishTrack(cara, "Listed");
    long playlistId =
        api.postJson("/playlists", cara, Map.of("title", "Before"))
            .json()
            .get("playlistId")
            .asLong();
    String details = "/playlists/" + playlistId;
    String entries = details + "/tracks";
    assertThat(api.get(details, null).json().get("title").asString()).isEqualTo("Before");
    assertThat(titles(entries)).isEmpty();

    api.patchJson(details, cara, Map.of("title", "After"));
    assertThat(api.get(details, null).json().get("title").asString()).isEqualTo("After");

    api.putEmpty(entries + "/" + trackId, cara);
    assertThat(titles(entries)).containsExactly("Listed");

    api.delete(entries + "/" + trackId, cara);
    assertThat(titles(entries)).isEmpty();

    api.delete(details, cara);
    assertProblem(api.get(details, null), 404, "PLAYLIST_NOT_FOUND");
  }

  private List<String> titles(String path) {
    return api.get(path, null).json().get("items").findValuesAsString("title");
  }

  private double hits(String cache) {
    return meters.counter("response.cache", "cache", cache, "result", "hit").count();
  }
}
