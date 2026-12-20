package org.hib6498.audio_streaming.integration;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.hib6498.audio_streaming.integration.ApiClient.Reply;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;

/** Deleting a track: its row, its playlist entries and its stored files all go. */
class TrackDeleteFlowTest extends AbstractIntegrationTest {
  private static final long ADA = 4001;
  private static final long BO = 4002;

  private String ada;
  private String bo;

  @BeforeEach
  void signIn() {
    seedUser(ADA, "ada_del", "Ada Del");
    seedUser(BO, "bo_del", "Bo Del");
    ada = token(ADA);
    bo = token(BO);
  }

  @Test
  void deleting_a_published_track_cleans_up_playlists_and_files() {
    long trackId = publishTrack(ada, "Doomed");
    long adaPlaylist = createPlaylist(ada, "Ada's");
    long boPlaylist = createPlaylist(bo, "Bo's");
    assertThat(api.putEmpty("/playlists/" + adaPlaylist + "/tracks/" + trackId, ada).status())
        .isEqualTo(204);
    assertThat(api.putEmpty("/playlists/" + boPlaylist + "/tracks/" + trackId, bo).status())
        .isEqualTo(204);
    assertThat(api.putFile("/tracks/" + trackId + "/artwork", ada, png(), "image/png").status())
        .isEqualTo(204);

    assertThat(exists(TRACK_BUCKET, "uploads/" + trackId + "/source")).isTrue();
    assertThat(exists(TRACK_BUCKET, "tracks/" + trackId + "/audio.ogg")).isTrue();
    assertThat(storedKeys(ASSET_BUCKET, "artwork/tracks/" + trackId + "/")).hasSize(1);

    // only the owner may delete
    assertProblem(api.delete("/tracks/" + trackId, bo), 403, "FORBIDDEN");
    assertProblem(api.delete("/tracks/" + trackId, null), 401, "UNAUTHENTICATED");
    assertThat(api.get("/tracks/" + trackId, null).status()).isEqualTo(200);

    Reply deleted = api.delete("/tracks/" + trackId, ada);
    assertThat(deleted.status()).as(deleted.text()).isEqualTo(204);

    assertProblem(api.get("/tracks/" + trackId, null), 404, "TRACK_NOT_FOUND");
    assertProblem(api.get("/tracks/" + trackId, ada), 404, "TRACK_NOT_FOUND");
    assertThat(
            api.get("/playlists/" + adaPlaylist + "/tracks", null).json().get("totalItems").asInt())
        .isZero();
    assertThat(
            api.get("/playlists/" + boPlaylist + "/tracks", null).json().get("totalItems").asInt())
        .isZero();
    assertThat(api.get("/playlists/" + adaPlaylist, null).status())
        .as("the playlist itself stays")
        .isEqualTo(200);

    assertThat(exists(TRACK_BUCKET, "uploads/" + trackId + "/source")).isFalse();
    assertThat(exists(TRACK_BUCKET, "tracks/" + trackId + "/audio.ogg")).isFalse();
    assertThat(storedKeys(ASSET_BUCKET, "artwork/tracks/" + trackId + "/")).isEmpty();

    assertProblem(api.delete("/tracks/" + trackId, ada), 404, "TRACK_NOT_FOUND");
  }

  @Test
  void an_unfinished_draft_can_be_deleted_too() {
    long draft = draftTrack(ada, "Never finished");

    assertThat(api.delete("/tracks/" + draft, ada).status()).isEqualTo(204);

    assertProblem(api.get("/tracks/" + draft, ada), 404, "TRACK_NOT_FOUND");
  }

  private long createPlaylist(String token, String title) {
    Reply created = api.postJson("/playlists", token, Map.of("title", title));
    assertThat(created.status()).as(created.text()).isEqualTo(201);
    return created.json().get("playlistId").asLong();
  }

  private boolean exists(String bucket, String key) {
    try {
      s3.headObject(HeadObjectRequest.builder().bucket(bucket).key(key).build());
      return true;
    } catch (NoSuchKeyException e) {
      return false;
    }
  }
}
