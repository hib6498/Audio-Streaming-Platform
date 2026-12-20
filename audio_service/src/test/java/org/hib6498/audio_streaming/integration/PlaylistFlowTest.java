package org.hib6498.audio_streaming.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Map;
import org.hib6498.audio_streaming.integration.ApiClient.Reply;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Playlists: create, fill, edit, empty, delete, and who may do what. */
class PlaylistFlowTest extends AbstractIntegrationTest {
  private static final long ADA = 5001;
  private static final long BO = 5002;

  private String ada;
  private String bo;

  @BeforeEach
  void signIn() {
    seedUser(ADA, "ada_pl", "Ada Pl");
    seedUser(BO, "bo_pl", "Bo Pl");
    ada = token(ADA);
    bo = token(BO);
  }

  @Test
  void a_playlist_lives_through_its_whole_life() {
    long trackId = publishTrack(ada, "Playlist material");

    Reply created =
        api.postJson("/playlists", ada, Map.of("title", "Road trip", "description", "Long drives"));
    assertThat(created.status()).as(created.text()).isEqualTo(201);
    long playlistId = created.json().get("playlistId").asLong();
    assertThat(created.headers().getLocation().getPath())
        .isEqualTo("/api/v1/playlists/" + playlistId);
    assertThat(created.json().get("owner").get("userId").asLong()).isEqualTo(ADA);

    // add, twice: same result
    assertThat(api.putEmpty("/playlists/" + playlistId + "/tracks/" + trackId, ada).status())
        .isEqualTo(204);
    assertThat(api.putEmpty("/playlists/" + playlistId + "/tracks/" + trackId, ada).status())
        .isEqualTo(204);

    // public reads
    JsonNode tracks = api.get("/playlists/" + playlistId + "/tracks", null).json();
    assertThat(tracks.get("totalItems").asInt()).isEqualTo(1);
    assertThat(tracks.get("items").get(0).get("trackId").asLong()).isEqualTo(trackId);
    assertThat(api.get("/playlists/" + playlistId, null).json().has("tracks")).isFalse();
    assertThat(
            api.get("/users/" + ADA + "/playlists?size=100", null)
                .json()
                .get("items")
                .findValuesAsText("playlistId"))
        .contains(String.valueOf(playlistId));
    assertThat(api.get("/playlists/" + playlistId + "/artwork", null).contentType())
        .startsWith("image/");

    // edit
    Reply edited = api.patchJson("/playlists/" + playlistId, ada, Map.of("title", "Road trip 2"));
    assertThat(edited.status()).isEqualTo(200);
    assertThat(edited.json().get("title").asText()).isEqualTo("Road trip 2");
    assertThat(edited.json().get("description").asText()).isEqualTo("Long drives");
    Reply cleared = api.patchJson("/playlists/" + playlistId, ada, "{ \"description\": null }");
    assertThat(cleared.json().get("description").isNull()).isTrue();
    assertProblem(
        api.patchJson("/playlists/" + playlistId, ada, Map.of()), 422, "VALIDATION_FAILED");

    // remove, twice: same result
    assertThat(api.delete("/playlists/" + playlistId + "/tracks/" + trackId, ada).status())
        .isEqualTo(204);
    assertThat(api.delete("/playlists/" + playlistId + "/tracks/" + trackId, ada).status())
        .isEqualTo(204);
    assertThat(
            api.get("/playlists/" + playlistId + "/tracks", null).json().get("totalItems").asInt())
        .isZero();

    // delete the playlist, never the track
    assertThat(api.delete("/playlists/" + playlistId, ada).status()).isEqualTo(204);
    assertProblem(api.get("/playlists/" + playlistId, null), 404, "PLAYLIST_NOT_FOUND");
    assertProblem(api.delete("/playlists/" + playlistId, ada), 404, "PLAYLIST_NOT_FOUND");
    assertThat(api.get("/tracks/" + trackId, null).status()).isEqualTo(200);
  }

  @Test
  void only_the_owner_changes_a_playlist() {
    long trackId = publishTrack(ada, "Owned");
    long playlistId =
        api.postJson("/playlists", ada, Map.of("title", "Mine")).json().get("playlistId").asLong();
    api.putEmpty("/playlists/" + playlistId + "/tracks/" + trackId, ada);

    assertProblem(
        api.patchJson("/playlists/" + playlistId, bo, Map.of("title", "x")), 403, "FORBIDDEN");
    assertProblem(api.delete("/playlists/" + playlistId, bo), 403, "FORBIDDEN");
    assertProblem(
        api.putEmpty("/playlists/" + playlistId + "/tracks/" + trackId, bo), 403, "FORBIDDEN");
    assertProblem(
        api.delete("/playlists/" + playlistId + "/tracks/" + trackId, bo), 403, "FORBIDDEN");
    assertProblem(api.postJson("/playlists", null, Map.of("title", "x")), 401, "UNAUTHENTICATED");
    assertThat(
            api.get("/playlists/" + playlistId + "/tracks", null).json().get("totalItems").asInt())
        .isEqualTo(1);
  }

  @Test
  void only_published_tracks_can_be_added() {
    long draft = draftTrack(ada, "Draft");
    long adaList =
        api.postJson("/playlists", ada, Map.of("title", "A")).json().get("playlistId").asLong();
    long boList =
        api.postJson("/playlists", bo, Map.of("title", "B")).json().get("playlistId").asLong();

    // the owner knows it exists, so: not ready. Anyone else: it does not exist.
    assertProblem(
        api.putEmpty("/playlists/" + adaList + "/tracks/" + draft, ada), 409, "TRACK_NOT_READY");
    assertProblem(
        api.putEmpty("/playlists/" + boList + "/tracks/" + draft, bo), 404, "TRACK_NOT_FOUND");
    // ownership of the playlist is checked before the track is even looked up
    assertProblem(api.putEmpty("/playlists/" + adaList + "/tracks/" + draft, bo), 403, "FORBIDDEN");
    assertProblem(
        api.putEmpty("/playlists/" + adaList + "/tracks/987654321", ada), 404, "TRACK_NOT_FOUND");
  }
}
