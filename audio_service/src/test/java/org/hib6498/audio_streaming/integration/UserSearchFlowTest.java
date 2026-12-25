package org.hib6498.audio_streaming.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class UserSearchFlowTest extends AbstractIntegrationTest {
  @BeforeEach
  void users() {
    seedUser(8101, "qz_marlow", "Quentin Marlow");
    seedUser(8102, "qzxmarlow", "Priya Raman");
  }

  @Test
  void a_name_is_found_despite_a_typo() {
    assertThat(idsFor("quentin")).containsExactly(8101L);
    assertThat(idsFor("quentn")).containsExactly(8101L);
  }

  @Test
  void a_two_letter_query_matches_the_start_of_a_name() {
    assertThat(idsFor("pr")).contains(8102L);
  }

  @Test
  void an_at_sign_searches_usernames_and_an_underscore_is_not_a_wildcard() {
    assertThat(idsFor("@qz_")).containsExactly(8101L);
    assertThat(idsFor("@qz")).containsExactly(8101L, 8102L);
  }

  @Test
  void a_percent_sign_is_not_a_wildcard() {
    assertThat(idsFor("%25%25")).isEmpty();
  }

  @Test
  void the_result_carries_the_username() {
    JsonNode first = api.get("/search/users?q=quentin", token(8101)).json().get(0);
    assertThat(first.get("username").asText()).isEqualTo("qz_marlow");
  }

  @Test
  void a_login_is_required() {
    assertProblem(api.get("/search/users?q=quentin", null), 401, "UNAUTHENTICATED");
  }

  @Test
  void a_query_that_is_too_short_is_400() {
    assertProblem(api.get("/search/users?q=a", token(8101)), 400, "MALFORMED_REQUEST");
  }

  private List<Long> idsFor(String query) {
    List<Long> ids = new ArrayList<>();
    api.get("/search/users?q=" + query, token(8101))
        .json()
        .forEach(user -> ids.add(user.get("userId").asLong()));
    return ids;
  }
}
