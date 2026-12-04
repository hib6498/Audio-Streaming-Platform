package org.hib6498.audio_streaming.user;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Instant;
import org.hib6498.audio_streaming.track.TrackEntity;
import org.hib6498.audio_streaming.track.TrackRepository;
import org.hib6498.audio_streaming.track.TrackRole;
import org.hib6498.audio_streaming.track.TrackStatus;
import org.hib6498.audio_streaming.track.TrackUserEntity;
import org.hib6498.audio_streaming.track.TrackUserKey;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Runs the artist queries against a real PostgreSQL: who counts as an artist, the order of the
 * artist list, and the tracks of one artist (as owner or as a featured artist). Needs Docker.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
@TestPropertySource(properties = "spring.jpa.hibernate.ddl-auto=validate")
class UserQueriesTest {

  @Container @ServiceConnection
  static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:18.4-bookworm");

  private static final Sort BY_NAME =
      Sort.by(Sort.Order.asc("displayName"), Sort.Order.asc("userId"));
  private static final Sort NEWEST_FIRST =
      Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("trackId"));

  @Autowired TestEntityManager em;
  @Autowired UserInfoRepository userInfoRepository;
  @Autowired TrackRepository trackRepository;

  // ---------------------------------------------------------------- GET /artists

  @Test
  void an_artist_is_an_owner_or_a_featured_artist_on_a_ready_track_and_nobody_else() {
    UserInfoEntity ada = user(7, "Ada");
    UserInfoEntity bo = user(9, "Bo");
    UserInfoEntity cy = user(11, "Cy");
    UserInfoEntity dee = user(13, "Dee");
    user(15, "Eve"); // has never made or featured on anything
    track("ready, Ada owns, Bo featured", TrackStatus.READY, ada, "2026-12-01T09:00:00Z", bo);
    track("encoding, Cy owns", TrackStatus.ENCODING, cy, "2026-12-01T10:00:00Z");
    track("failed, Dee owns", TrackStatus.FAILED, dee, "2026-12-01T11:00:00Z");
    em.flush();
    em.clear();

    Page<UserInfoEntity> result =
        userInfoRepository.findArtistsOfReadyTracks(PageRequest.of(0, 10, BY_NAME));

    assertThat(result.getContent())
        .extracting(UserInfoEntity::getDisplayName)
        .containsExactly("Ada", "Bo");
    assertThat(result.getTotalElements()).isEqualTo(2);
  }

  @Test
  void a_user_with_many_ready_tracks_is_listed_once_and_ties_go_by_id() {
    UserInfoEntity first = user(7, "Same");
    UserInfoEntity second = user(5, "Same");
    UserInfoEntity zed = user(3, "Zed");
    track("one", TrackStatus.READY, first, "2026-12-01T09:00:00Z", zed);
    track("two", TrackStatus.READY, first, "2026-12-01T10:00:00Z", zed);
    track("three", TrackStatus.READY, second, "2026-12-01T11:00:00Z");
    em.flush();
    em.clear();

    Page<UserInfoEntity> result =
        userInfoRepository.findArtistsOfReadyTracks(PageRequest.of(0, 10, BY_NAME));

    assertThat(result.getContent())
        .extracting(UserInfoEntity::getUserId)
        .containsExactly(5L, 7L, 3L);
    assertThat(result.getTotalElements()).isEqualTo(3);
  }

  // ---------------------------------------------------------------- GET /users/{id}/tracks

  @Test
  void a_users_tracks_include_features_exclude_unready_and_come_newest_first() {
    UserInfoEntity ada = user(7, "Ada");
    UserInfoEntity bo = user(9, "Bo");
    track("Ada's old one", TrackStatus.READY, ada, "2026-12-01T09:00:00Z");
    track("Bo's, Ada featured", TrackStatus.READY, bo, "2026-12-01T10:00:00Z", ada);
    track("Ada's, still encoding", TrackStatus.ENCODING, ada, "2026-12-01T11:00:00Z");
    track("Bo's own", TrackStatus.READY, bo, "2026-12-01T12:00:00Z");
    em.flush();
    em.clear();

    Page<TrackEntity> result =
        trackRepository.findByArtistWithStatus(
            7L, TrackStatus.READY, PageRequest.of(0, 10, NEWEST_FIRST));

    assertThat(result.getContent())
        .extracting(TrackEntity::getTitle)
        .containsExactly("Bo's, Ada featured", "Ada's old one");
    assertThat(result.getTotalElements()).isEqualTo(2);
  }

  @Test
  void a_user_with_no_tracks_gets_an_empty_page() {
    user(7, "Ada");
    em.flush();

    Page<TrackEntity> result =
        trackRepository.findByArtistWithStatus(
            7L, TrackStatus.READY, PageRequest.of(0, 10, NEWEST_FIRST));

    assertThat(result.getContent()).isEmpty();
    assertThat(result.getTotalElements()).isZero();
  }

  // ---------------------------------------------------------------- helpers

  private UserInfoEntity user(long id, String name) {
    return em.persist(
        new UserInfoEntity().setUserId(id).setUsername("user" + id).setDisplayName(name));
  }

  private TrackEntity track(
      String title,
      TrackStatus status,
      UserInfoEntity owner,
      String createdAt,
      UserInfoEntity... featured) {
    TrackEntity track = em.persist(new TrackEntity().setTitle(title).setTrackStatus(status));
    link(track, owner, TrackRole.OWNER);
    for (UserInfoEntity user : featured) link(track, user, TrackRole.FEATURE);
    em.flush();
    // created_at is set on insert, so pin it afterwards to control the order.
    em.getEntityManager()
        .createNativeQuery("UPDATE tracks SET created_at = :at WHERE track_id = :id")
        .setParameter("at", Timestamp.from(Instant.parse(createdAt)))
        .setParameter("id", track.getTrackId())
        .executeUpdate();
    return track;
  }

  private void link(TrackEntity track, UserInfoEntity user, TrackRole role) {
    em.persist(
        new TrackUserEntity()
            .setKey(new TrackUserKey().setTrackId(track.getTrackId()).setUserId(user.getUserId()))
            .setTrack(track)
            .setUserInfo(user)
            .setRole(role));
  }
}
