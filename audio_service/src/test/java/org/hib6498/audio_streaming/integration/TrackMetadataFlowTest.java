package org.hib6498.audio_streaming.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Map;
import org.hib6498.audio_streaming.integration.ApiClient.Reply;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Editing a track: who may, what changes, and the artwork. */
class TrackMetadataFlowTest extends AbstractIntegrationTest {
  private static final long ADA = 3001;
  private static final long BO = 3002;

  private String ada;
  private String bo;

  @BeforeEach
  void signIn() {
    seedUser(ADA, "ada_meta", "Ada Meta");
    seedUser(BO, "bo_meta", "Bo Meta");
    ada = token(ADA);
    bo = token(BO);
  }

  @Test
  void the_owner_edits_title_and_featured_artists() {
    long trackId = publishTrack(ada, "Working title");

    Reply patched =
        api.patchJson(
            "/tracks/" + trackId,
            ada,
            Map.of("title", "  Final title  ", "featuredArtistIds", List.of(BO)));

    assertThat(patched.status()).as(patched.text()).isEqualTo(200);
    JsonNode track = patched.json();
    assertThat(track.get("title").asText()).isEqualTo("Final title");
    assertThat(track.get("owner").get("userId").asLong()).isEqualTo(ADA);
    assertThat(track.get("featuredArtists")).hasSize(1);
    assertThat(track.get("featuredArtists").get(0).get("userId").asLong()).isEqualTo(BO);

    // a title-only patch leaves the featured artists alone
    Reply titleOnly = api.patchJson("/tracks/" + trackId, ada, Map.of("title", "Renamed"));
    assertThat(titleOnly.status()).isEqualTo(200);
    assertThat(titleOnly.json().get("featuredArtists")).hasSize(1);

    // [] removes them
    Reply cleared =
        api.patchJson("/tracks/" + trackId, ada, Map.of("featuredArtistIds", List.of()));
    assertThat(cleared.json().get("featuredArtists")).isEmpty();

    // the public sees the result
    assertThat(api.get("/tracks/" + trackId, null).json().get("title").asText())
        .isEqualTo("Renamed");
  }

  @Test
  void bad_edits_are_rejected_with_field_errors() {
    long trackId = publishTrack(ada, "Valid");

    assertProblem(api.patchJson("/tracks/" + trackId, ada, Map.of()), 422, "VALIDATION_FAILED");
    assertProblem(
        api.patchJson("/tracks/" + trackId, ada, "{ \"title\": \"   \" }"),
        422,
        "VALIDATION_FAILED");
    assertProblem(
        api.patchJson("/tracks/" + trackId, ada, Map.of("featuredArtistIds", List.of(ADA))),
        422,
        "VALIDATION_FAILED");
  }

  @Test
  void someone_else_cannot_edit_a_published_track_and_cannot_see_a_draft() {
    long published = publishTrack(ada, "Published");
    long draft = draftTrack(ada, "Draft");

    assertProblem(
        api.patchJson("/tracks/" + published, bo, Map.of("title", "mine now")), 403, "FORBIDDEN");
    assertProblem(
        api.patchJson("/tracks/" + draft, bo, Map.of("title", "mine now")), 404, "TRACK_NOT_FOUND");
    assertProblem(
        api.putFile("/tracks/" + published + "/artwork", bo, png(), "image/png"), 403, "FORBIDDEN");
    assertProblem(
        api.patchJson("/tracks/" + published, null, Map.of("title", "x")), 401, "UNAUTHENTICATED");

    assertThat(api.get("/tracks/" + published, null).json().get("title").asText())
        .isEqualTo("Published");
  }

  @Test
  void artwork_defaults_then_follows_the_upload() {
    long trackId = publishTrack(ada, "With cover");

    Reply before = api.get("/tracks/" + trackId + "/artwork", null);
    assertThat(before.status()).isEqualTo(200);
    assertThat(before.contentType()).startsWith("image/");

    byte[] cover = png();
    Reply put = api.putFile("/tracks/" + trackId + "/artwork", ada, cover, "image/png");
    assertThat(put.status()).as(put.text()).isEqualTo(204);

    Reply after = api.get("/tracks/" + trackId + "/artwork", null);
    assertThat(after.status()).isEqualTo(200);
    assertThat(after.contentType()).startsWith("image/png");
    assertThat(after.body()).isEqualTo(cover);

    // text sent as an image is refused
    Reply fake =
        api.putFile("/tracks/" + trackId + "/artwork", ada, "not an image".getBytes(), "image/png");
    assertThat(fake.status()).isBetween(400, 499);
    assertThat(api.get("/tracks/" + trackId + "/artwork", null).body()).isEqualTo(cover);
  }

  @Test
  void replacing_artwork_leaves_exactly_one_stored_image() {
    long trackId = publishTrack(ada, "Two covers");
    String prefix = "artwork/tracks/" + trackId + "/";

    assertThat(api.putFile("/tracks/" + trackId + "/artwork", ada, png(), "image/png").status())
        .isEqualTo(204);
    List<String> first = storedKeys(ASSET_BUCKET, prefix);
    assertThat(first).hasSize(1);

    assertThat(api.putFile("/tracks/" + trackId + "/artwork", ada, png(), "image/png").status())
        .isEqualTo(204);
    List<String> second = storedKeys(ASSET_BUCKET, prefix);

    assertThat(second).hasSize(1).doesNotContainAnyElementsOf(first);
    assertThat(api.get("/tracks/" + trackId + "/artwork", null).status()).isEqualTo(200);
  }
}
