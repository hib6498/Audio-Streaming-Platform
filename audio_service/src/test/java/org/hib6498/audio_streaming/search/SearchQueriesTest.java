package org.hib6498.audio_streaming.search;

import static org.assertj.core.api.Assertions.assertThat;

import org.hib6498.audio_streaming.track.TrackEntity;
import org.hib6498.audio_streaming.track.TrackRole;
import org.hib6498.audio_streaming.track.TrackUserEntity;
import org.hib6498.audio_streaming.track.domain.TrackStatus;
import org.hib6498.audio_streaming.user.UserInfoEntity;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** The public search queries against a real PostgreSQL. Needs Docker. */
@DataJpaTest
@Import(SearchQueries.class)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
@TestPropertySource(properties = "spring.jpa.hibernate.ddl-auto=validate")
class SearchQueriesTest {

  @Container @ServiceConnection
  static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:18.4-bookworm");

  @Autowired TestEntityManager em;
  @Autowired SearchQueries queries;

  @Test
  void title_matches_come_before_the_tracks_of_a_matching_artist() {
    UserInfoEntity river = user(7, "River Stone");
    UserInfoEntity ada = user(9, "Ada");
    long byArtist = track("Night Drive", TrackStatus.READY, river);
    long byTitle = track("River", TrackStatus.READY, ada);
    flush();

    assertThat(queries.trackIds("river", 10, 0)).containsExactly(byTitle, byArtist);
    assertThat(queries.countTracks("river")).isEqualTo(2);
    assertThat(queries.trackIds("river", 1, 1)).containsExactly(byArtist);
    assertThat(queries.artistIds("river", 10, 0)).containsExactly(7L, 9L);
    assertThat(queries.countArtists("river")).isEqualTo(2);
  }

  @Test
  void a_track_matched_both_ways_is_listed_once_and_a_typo_still_finds_it() {
    UserInfoEntity river = user(7, "River Stone");
    long both = track("River", TrackStatus.READY, river);
    flush();

    assertThat(queries.trackIds("river", 10, 0)).containsExactly(both);
    assertThat(queries.trackIds("rivr", 10, 0)).containsExactly(both);
  }

  @Test
  void unpublished_tracks_and_users_with_none_are_invisible() {
    UserInfoEntity ada = user(7, "Harbor");
    user(9, "Harbor Two");
    track("Harbor Lights", TrackStatus.ENCODING, ada);
    flush();

    assertThat(queries.trackIds("harbor", 10, 0)).isEmpty();
    assertThat(queries.artistIds("harbor", 10, 0)).isEmpty();
    assertThat(queries.countArtists("harbor")).isZero();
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
