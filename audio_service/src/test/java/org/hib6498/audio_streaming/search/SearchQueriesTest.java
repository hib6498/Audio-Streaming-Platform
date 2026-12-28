package org.hib6498.audio_streaming.search;

import static org.assertj.core.api.Assertions.assertThat;

import org.hib6498.audio_streaming.track.TrackEntity;
import org.hib6498.audio_streaming.track.TrackRole;
import org.hib6498.audio_streaming.track.TrackUserEntity;
import org.hib6498.audio_streaming.track.domain.TrackStatus;
import org.hib6498.audio_streaming.user.UserInfoEntity;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** The public search queries against a real PostgreSQL. Needs Docker. */
@DataJpaTest
@Import(SearchQueries.class)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
@TestPropertySource(properties = "spring.jpa.hibernate.ddl-auto=validate")
class SearchQueriesTest {

  @Container @ServiceConnection
  static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18.4-bookworm");

  @Autowired TestEntityManager em;
  @Autowired SearchQueries queries;

  @Test
  void title_matches_come_before_the_tracks_of_a_matching_artist() {
    UserInfoEntity river = user(7, "River Stone");
    UserInfoEntity ada = user(9, "Ada");
    long byArtist = track("Night Drive", TrackStatus.READY, river);
    long byTitle = track("River", TrackStatus.READY, ada);
    flush();

    assertThat(queries.trackIds("river")).containsExactly(byTitle, byArtist);
    assertThat(queries.artistIds("river")).containsExactly(7L, 9L);
  }

  @Test
  void a_track_matched_both_ways_is_listed_once_and_a_typo_still_finds_it() {
    UserInfoEntity river = user(7, "River Stone");
    long both = track("River", TrackStatus.READY, river);
    flush();

    assertThat(queries.trackIds("river")).containsExactly(both);
    assertThat(queries.trackIds("rivr")).containsExactly(both);
  }

  @Test
  void unpublished_tracks_and_users_with_none_are_invisible() {
    UserInfoEntity ada = user(7, "Harbor");
    user(9, "Harbor Two");
    track("Harbor Lights", TrackStatus.ENCODING, ada);
    flush();

    assertThat(queries.trackIds("harbor")).isEmpty();
    assertThat(queries.artistIds("harbor")).isEmpty();
  }

  @Test
  void an_old_exact_or_starting_title_is_not_lost_among_many_newer_matches() {
    UserInfoEntity ada = user(7, "Ada");
    long exact = track("Tide", TrackStatus.READY, ada);
    long starting = track("Tide Pool", TrackStatus.READY, ada);
    for (int i = 0; i < 2001; i++) track("High tide " + i, TrackStatus.READY, ada);
    flush();

    assertThat(queries.trackIds("tide")).hasSize(200).startsWith(exact, starting);
  }

  private UserInfoEntity user(long id, String name) {
    return em.persist(
        new UserInfoEntity().setUserId(id).setUsername("user" + id).setDisplayName(name));
  }

  private long track(String title, TrackStatus status, UserInfoEntity owner) {
    TrackEntity track = em.persist(new TrackEntity().setTitle(title).setTrackStatus(status));
    em.persist(TrackUserEntity.of(track, owner.getUserId(), TrackRole.OWNER));
    return track.getTrackId();
  }

  private void flush() {
    em.flush();
    em.clear();
  }
}
