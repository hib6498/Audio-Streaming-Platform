package org.hib6498.audio_streaming.integration;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.hib6498.audio_streaming.integration.ApiClient.Reply;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * What auth_service being down, slow or forgetful means for audio_service (Phase 8). The point:
 * browsing, playback and everything for users the replica already knows keep working with no
 * auth_service at all; only a user the replica has never seen needs it, and then the answer is a
 * clean, retryable 503 AUTH_UNAVAILABLE. FakeAuthService is not started unless a test starts it.
 */
class AuthOutageFlowTest extends AbstractIntegrationTest {
  private static final long OWNER = 9001;
  private static final long NEWCOMER = 9102;
  private static final long RETURNING = 9103;
  private static final long HOST = 9104;
  private static final long FEATURED = 9105;
  private static final long STRANGER = 9106;
  private static final long REVOKED_A = 9107;
  private static final long REVOKED_B = 9108;
  private static final long SLOW = 9109;

  @Test
  void browsing_playback_and_known_users_work_with_auth_service_down() {
    seedUser(OWNER, "owner_out", "Owner Out");
    String owner = token(OWNER);
    long trackId = publishTrack(owner, "Heard in the outage");
    // auth_service is down for everything below: the fake was never started

    assertThat(api.get("/tracks", null).status()).isEqualTo(200);
    assertThat(api.get("/tracks/" + trackId, null).status()).isEqualTo(200);
    Reply stream = api.get("/tracks/" + trackId + "/stream-url", owner);
    assertThat(stream.status()).as(stream.text()).isEqualTo(200);
    assertThat(
            api.get("/artists?size=100", null)
                .json()
                .get("items")
                .findValuesAsString("displayName"))
        .contains("Owner Out");
    assertThat(api.get("/users/" + OWNER + "/tracks", null).status()).isEqualTo(200);
    assertThat(api.get("/users/" + OWNER + "/playlists", null).status()).isEqualTo(200);
    assertThat(api.get("/me/tracks", owner).status()).isEqualTo(200);

    // a known user can also write: the replica answers "who is this?"
    Reply playlist = api.postJson("/playlists", owner, Map.of("title", "Outage mix"));
    assertThat(playlist.status()).as(playlist.text()).isEqualTo(201);
    long playlistId = playlist.json().get("playlistId").asLong();
    Reply added = api.putEmpty("/playlists/" + playlistId + "/tracks/" + trackId, owner);
    assertThat(added.status()).as(added.text()).isEqualTo(204);
    assertThat(api.get("/playlists/" + playlistId + "/tracks", owner).json().get("items"))
        .hasSize(1);
    Reply upload = startUpload(owner, "Another while it is down", 100);
    assertThat(upload.status()).as(upload.text()).isEqualTo(201);
  }

  @Test
  void a_user_the_replica_has_never_seen_gets_a_retryable_503_and_nothing_is_created() {
    String newcomer = token(NEWCOMER);

    Reply upload = startUpload(newcomer, "Cannot start", 100);
    assertProblem(upload, 503, "AUTH_UNAVAILABLE");
    assertThat(upload.json().get("detail").asString()).doesNotContain("localhost");

    Reply playlist = api.postJson("/playlists", newcomer, Map.of("title", "Cannot create"));
    assertProblem(playlist, 503, "AUTH_UNAVAILABLE");

    assertThat(api.get("/me/tracks", newcomer).json().get("items")).isEmpty();
    assertThat(userInfoRepository.findById(NEWCOMER)).isEmpty();
  }

  @Test
  void once_auth_service_is_back_the_same_request_works_and_the_user_is_kept() {
    String returning = token(RETURNING);
    assertProblem(startUpload(returning, "Too early", 100), 503, "AUTH_UNAVAILABLE");

    AUTH.addUser(RETURNING, "back_again", "Back Again");
    AUTH.start();
    Reply first = startUpload(returning, "Now it works", 100);
    assertThat(first.status()).as(first.text()).isEqualTo(201);
    assertThat(userInfoRepository.findById(RETURNING))
        .hasValueSatisfying(user -> assertThat(user.getDisplayName()).isEqualTo("Back Again"));

    // the user is in the replica now: the next request does not need auth_service
    AUTH.stop();
    Reply second = startUpload(returning, "And with it gone again", 100);
    assertThat(second.status()).as(second.text()).isEqualTo(201);
  }

  @Test
  void featuring_a_user_the_replica_lacks_needs_auth_service_and_changes_nothing_without_it() {
    seedUser(HOST, "host_out", "Host Out");
    String host = token(HOST);
    long trackId = draftTrack(host, "Needs a guest");

    Reply down =
        api.patchJson("/tracks/" + trackId, host, Map.of("featuredArtistIds", List.of(FEATURED)));
    assertProblem(down, 503, "AUTH_UNAVAILABLE");
    assertThat(api.get("/tracks/" + trackId, host).json().get("featuredArtists")).isEmpty();

    AUTH.addUser(FEATURED, "dee_out", "Dee Featured");
    AUTH.start();
    Reply up =
        api.patchJson("/tracks/" + trackId, host, Map.of("featuredArtistIds", List.of(FEATURED)));
    assertThat(up.status()).as(up.text()).isEqualTo(200);
    JsonNode featured = up.json().get("featuredArtists");
    assertThat(featured).hasSize(1);
    assertThat(featured.get(0).get("displayName").asString()).isEqualTo("Dee Featured");
  }

  @Test
  void a_user_auth_service_does_not_know_either_is_403_not_503() {
    AUTH.start(); // up, but it has never heard of the stranger

    Reply upload = startUpload(token(STRANGER), "Who are you", 100);

    assertProblem(upload, 403, "FORBIDDEN");
  }

  @Test
  void
      a_service_token_that_auth_service_no_longer_accepts_is_replaced_without_the_caller_noticing() {
    AUTH.addUser(REVOKED_A, "rev_a", "Rev A");
    AUTH.addUser(REVOKED_B, "rev_b", "Rev B");
    AUTH.start();
    assertThat(startUpload(token(REVOKED_A), "First", 100).status()).isEqualTo(201);

    int loginsBefore = AUTH.logins();
    AUTH.revokeServiceTokens();
    Reply second = startUpload(token(REVOKED_B), "Second", 100);

    assertThat(second.status()).as(second.text()).isEqualTo(201);
    assertThat(AUTH.logins())
        .as("one new login, then the call succeeded")
        .isEqualTo(loginsBefore + 1);
  }

  @Test
  void a_hanging_auth_service_costs_a_request_seconds_not_a_thread_forever() {
    AUTH.addUser(SLOW, "slow_out", "Slow Out");
    AUTH.start();
    AUTH.hang(true);

    long started = System.nanoTime();
    Reply upload = startUpload(token(SLOW), "Waiting", 100);
    Duration waited = Duration.ofNanos(System.nanoTime() - started);

    assertProblem(upload, 503, "AUTH_UNAVAILABLE");
    assertThat(waited)
        .as("bounded by the read timeout (2 s), twice at most")
        .isLessThan(Duration.ofSeconds(9));
  }
}
