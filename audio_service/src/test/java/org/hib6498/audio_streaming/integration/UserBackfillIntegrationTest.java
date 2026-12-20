package org.hib6498.audio_streaming.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.hib6498.audio_streaming.exceptions.AuthUnavailableException;
import org.hib6498.audio_streaming.user.UserBackfill;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * The replica filled from auth_service over real HTTP, with the real client, token manager and
 * database: users it never heard about appear, a second run changes nothing, a changed name is
 * corrected, and an outage is reported instead of half-done silently.
 */
class UserBackfillIntegrationTest extends AbstractIntegrationTest {
  private static final long FIRST = 20_001;
  private static final int COUNT = 205; // three pages of up to 100

  @Autowired UserBackfill backfill;

  @Test
  void users_the_replica_never_heard_about_are_added_page_by_page_and_a_rerun_changes_nothing() {
    for (long id = FIRST; id < FIRST + COUNT; id++) {
      AUTH.addUser(id, "backfill_" + id, "Backfilled " + id);
    }
    assertThat(api.get("/users/" + FIRST + "/playlists", null).status())
        .as("before: the replica does not know this user")
        .isEqualTo(404);
    AUTH.start();
    int pagesBefore = AUTH.pageCalls();

    UserBackfill.Result first = backfill.run();

    assertThat(first).isEqualTo(new UserBackfill.Result(COUNT, COUNT, 0));
    assertThat(AUTH.pageCalls() - pagesBefore).isEqualTo(3);
    assertThat(userInfoRepository.findById(FIRST + COUNT - 1))
        .hasValueSatisfying(
            user -> assertThat(user.getUsername()).isEqualTo("backfill_" + (FIRST + COUNT - 1)));
    assertThat(api.get("/users/" + FIRST + "/playlists", null).status())
        .as("after: they are a user here too")
        .isEqualTo(200);

    UserBackfill.Result second = backfill.run();
    assertThat(second).isEqualTo(new UserBackfill.Result(COUNT, 0, 0));
  }

  @Test
  void a_display_name_that_changed_is_corrected() {
    long id = 20_500;
    AUTH.addUser(id, "renamed_user", "Before");
    AUTH.start();
    backfill.run();
    assertThat(userInfoRepository.findById(id).orElseThrow().getDisplayName()).isEqualTo("Before");

    AUTH.rename(id, "After");
    UserBackfill.Result result = backfill.run();

    assertThat(result.corrected()).isEqualTo(1);
    assertThat(userInfoRepository.findById(id).orElseThrow().getDisplayName()).isEqualTo("After");
  }

  @Test
  void with_auth_service_down_the_run_ends_with_an_outage() {
    assertThatThrownBy(backfill::run).isInstanceOf(AuthUnavailableException.class);
  }
}
