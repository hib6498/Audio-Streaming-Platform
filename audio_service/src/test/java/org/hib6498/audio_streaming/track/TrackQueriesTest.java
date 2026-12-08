package org.hib6498.audio_streaming.track;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import org.assertj.core.groups.Tuple;
import org.hib6498.audio_streaming.user.UserInfoEntity;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Runs the track queries against a real PostgreSQL: ordering, the owner/status filters, the count
 * behind the paging, and the batch load of artists. Needs Docker.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
@TestPropertySource(properties = "spring.jpa.hibernate.ddl-auto=validate")
class TrackQueriesTest {

  @Container @ServiceConnection
  static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:18.4-bookworm");

  private static final Sort NEWEST_FIRST =
      Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("trackId"));

  @Autowired TestEntityManager em;
  @Autowired TrackRepository trackRepository;
  @Autowired TrackUserRepository trackUserRepository;

  private static Pageable page(int page, int size) {
    return PageRequest.of(page, size, NEWEST_FIRST);
  }

  @Test
  void ready_tracks_come_newest_first_and_the_id_breaks_ties() {
    UserInfoEntity ada = user(7, "Ada");
    track("oldest", TrackStatus.READY, ada, "2026-12-01T09:00:00Z");
    track("middle", TrackStatus.READY, ada, "2026-12-01T10:00:00Z");
    track("same time, lower id", TrackStatus.READY, ada, "2026-12-01T11:00:00Z");
    track("same time, higher id", TrackStatus.READY, ada, "2026-12-01T11:00:00Z");
    track("newest but encoding", TrackStatus.ENCODING, ada, "2026-12-01T12:00:00Z");
    em.flush();
    em.clear();

    Page<TrackEntity> result = trackRepository.findByTrackStatus(TrackStatus.READY, page(0, 10));

    assertThat(result.getContent())
        .extracting(TrackEntity::getTitle)
        .containsExactly("same time, higher id", "same time, lower id", "middle", "oldest");
    assertThat(result.getTotalElements()).isEqualTo(4);
  }

  @Test
  void paging_slices_the_same_order_and_reports_the_total() {
    UserInfoEntity ada = user(7, "Ada");
    track("a", TrackStatus.READY, ada, "2026-12-01T09:00:00Z");
    track("b", TrackStatus.READY, ada, "2026-12-01T10:00:00Z");
    track("c", TrackStatus.READY, ada, "2026-12-01T11:00:00Z");
    em.flush();
    em.clear();

    Page<TrackEntity> second = trackRepository.findByTrackStatus(TrackStatus.READY, page(1, 2));

    assertThat(second.getContent()).extracting(TrackEntity::getTitle).containsExactly("a");
    assertThat(second.getTotalElements()).isEqualTo(3);
    assertThat(second.getTotalPages()).isEqualTo(2);
  }

  @Test
  void my_tracks_are_the_ones_i_own_in_every_status_and_not_the_ones_i_only_feature_on() {
    UserInfoEntity ada = user(7, "Ada");
    UserInfoEntity bo = user(9, "Bo");
    track("ada ready", TrackStatus.READY, ada, "2026-12-01T09:00:00Z");
    track("ada encoding", TrackStatus.ENCODING, ada, "2026-12-01T10:00:00Z");
    track("ada failed", TrackStatus.FAILED, ada, "2026-12-01T11:00:00Z");
    track("bo ready, ada featured", TrackStatus.READY, bo, "2026-12-01T12:00:00Z", ada);
    em.flush();
    em.clear();

    Page<TrackEntity> result = trackRepository.findOwnedBy(7L, page(0, 10));

    assertThat(result.getContent())
        .extracting(TrackEntity::getTitle)
        .containsExactly("ada failed", "ada encoding", "ada ready");
    assertThat(result.getTotalElements()).isEqualTo(3);
  }

  @Test
  void my_tracks_can_be_narrowed_to_one_status() {
    UserInfoEntity ada = user(7, "Ada");
    track("ready", TrackStatus.READY, ada, "2026-12-01T09:00:00Z");
    track("failed 1", TrackStatus.FAILED, ada, "2026-12-01T10:00:00Z");
    track("failed 2", TrackStatus.FAILED, ada, "2026-12-01T11:00:00Z");
    em.flush();
    em.clear();

    Page<TrackEntity> result =
        trackRepository.findOwnedByWithStatus(7L, TrackStatus.FAILED, page(0, 10));

    assertThat(result.getContent())
        .extracting(TrackEntity::getTitle)
        .containsExactly("failed 2", "failed 1");
    assertThat(result.getTotalElements()).isEqualTo(2);
  }

  @Test
  void the_artists_of_a_whole_page_load_in_one_query() {
    UserInfoEntity ada = user(7, "Ada");
    UserInfoEntity bo = user(9, "Bo");
    UserInfoEntity cy = user(12, "Cy");
    TrackEntity first = track("first", TrackStatus.READY, ada, "2026-12-01T09:00:00Z", bo, cy);
    TrackEntity second = track("second", TrackStatus.READY, bo, "2026-12-01T10:00:00Z");
    em.flush();
    em.clear();

    List<TrackUserEntity> rows =
        trackUserRepository.findByTrackIds(List.of(first.getTrackId(), second.getTrackId()));

    assertThat(rows)
        .extracting(
            row -> row.getKey().getTrackId(), TrackUserEntity::userId, TrackUserEntity::getRole)
        .containsExactlyInAnyOrder(
            Tuple.tuple(first.getTrackId(), 7L, TrackRole.OWNER),
            Tuple.tuple(first.getTrackId(), 9L, TrackRole.FEATURE),
            Tuple.tuple(first.getTrackId(), 12L, TrackRole.FEATURE),
            Tuple.tuple(second.getTrackId(), 9L, TrackRole.OWNER));
  }

  @Test
  void ownership_is_asked_by_track_user_and_role() {
    UserInfoEntity ada = user(7, "Ada");
    UserInfoEntity bo = user(9, "Bo");
    TrackEntity track = track("t", TrackStatus.READY, ada, "2026-12-01T09:00:00Z", bo);
    em.flush();
    em.clear();

    assertThat(
            trackUserRepository.existsByKey_TrackIdAndKey_UserIdAndRole(
                track.getTrackId(), 7L, TrackRole.OWNER))
        .isTrue();
    assertThat(
            trackUserRepository.existsByKey_TrackIdAndKey_UserIdAndRole(
                track.getTrackId(), 9L, TrackRole.OWNER))
        .isFalse();
    assertThat(
            trackUserRepository.existsByKey_TrackIdAndKey_UserIdAndRole(
                track.getTrackId(), 9L, TrackRole.FEATURE))
        .isTrue();
  }

  // ---------------------------------------------------------------- the tracks of one artist

  @Test
  void an_artists_tracks_include_features_exclude_unready_and_come_newest_first() {
    UserInfoEntity ada = user(7, "Ada");
    UserInfoEntity bo = user(9, "Bo");
    track("Ada's old one", TrackStatus.READY, ada, "2026-12-01T09:00:00Z");
    track("Bo's, Ada featured", TrackStatus.READY, bo, "2026-12-01T10:00:00Z", ada);
    track("Ada's, still encoding", TrackStatus.ENCODING, ada, "2026-12-01T11:00:00Z");
    track("Bo's own", TrackStatus.READY, bo, "2026-12-01T12:00:00Z");
    em.flush();
    em.clear();

    Page<TrackEntity> result =
        trackRepository.findByArtistWithStatus(7L, TrackStatus.READY, page(0, 10));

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
        trackRepository.findByArtistWithStatus(7L, TrackStatus.READY, page(0, 10));

    assertThat(result.getContent()).isEmpty();
    assertThat(result.getTotalElements()).isZero();
  }

  @Test
  void a_track_is_found_with_its_artists_and_a_stream_key_round_trips() {
    UserInfoEntity ada = user(7, "Ada");
    TrackEntity track = track("t", TrackStatus.READY, ada, "2026-12-01T09:00:00Z");
    track.setStreamKey("tracks/" + track.getTrackId() + "/audio.ogg");
    em.flush();
    em.clear();

    TrackEntity found = trackRepository.findByIdWithFeatures(track.getTrackId()).orElseThrow();

    assertThat(found.getStreamKey()).isEqualTo("tracks/" + track.getTrackId() + "/audio.ogg");
    assertThat(found.getFeatures()).hasSize(1);
    assertThat(found.getFeatures().get(0).userId()).isEqualTo(7L);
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
    // created_at is set by the database on insert, so pin it afterwards to control the order.
    em.getEntityManager()
        .createNativeQuery("UPDATE tracks SET created_at = :at WHERE track_id = :id")
        .setParameter("at", Timestamp.from(Instant.parse(createdAt)))
        .setParameter("id", track.getTrackId())
        .executeUpdate();
    return track;
  }

  private void link(TrackEntity track, UserInfoEntity user, TrackRole role) {
    em.persist(TrackUserEntity.of(track, user.getUserId(), role));
  }
}
