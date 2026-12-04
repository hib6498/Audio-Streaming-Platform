package org.hib6498.audio_streaming.playlist;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import org.hib6498.audio_streaming.track.TrackEntity;
import org.hib6498.audio_streaming.track.TrackStatus;
import org.hib6498.audio_streaming.user.UserInfoEntity;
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
 * Runs the playlist queries against a real PostgreSQL, with the schema built by Flyway (including
 * V6) and checked against the entities: the order of a playlist, the READY filter and its count,
 * the insert that cannot fail twice, and the deletes. Needs Docker.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
@TestPropertySource(properties = "spring.jpa.hibernate.ddl-auto=validate")
class PlaylistQueriesTest {

  @Container @ServiceConnection
  static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:18.4-bookworm");

  private static final Sort NEWEST_FIRST =
      Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("playlistId"));

  @Autowired TestEntityManager em;
  @Autowired PlaylistRepository playlistRepository;
  @Autowired PlaylistTrackRepository playlistTrackRepository;

  // ---------------------------------------------------------------- a playlist's tracks

  @Test
  void tracks_come_in_the_order_they_were_added_then_by_id_and_only_ready_ones_count() {
    UserInfoEntity ada = user(7, "Ada");
    PlaylistEntity playlist = playlist("Road trip", ada, "2026-12-01T09:00:00Z");
    TrackEntity first = track("first added", TrackStatus.READY);
    TrackEntity second = track("second added, same time as third", TrackStatus.READY);
    TrackEntity third = track("third added, same time as second", TrackStatus.READY);
    TrackEntity encoding = track("still encoding", TrackStatus.ENCODING);
    TrackEntity failed = track("failed", TrackStatus.FAILED);
    em.flush();

    // Inserted out of id order on purpose: the order has to come from added_at.
    add(playlist, third, "2026-12-01T10:00:00Z");
    add(playlist, second, "2026-12-01T10:00:00Z");
    add(playlist, first, "2026-12-01T09:30:00Z");
    add(playlist, encoding, "2026-12-01T09:00:00Z");
    add(playlist, failed, "2026-12-01T09:10:00Z");
    em.flush();
    em.clear();

    Page<TrackEntity> result =
        playlistTrackRepository.findReadyTracks(
            playlist.getPlaylistId(), PageRequest.of(0, 10, Sort.unsorted()));

    assertThat(result.getContent())
        .extracting(TrackEntity::getTitle)
        .containsExactly(
            "first added", "second added, same time as third", "third added, same time as second");
    // The count skips the tracks that are not READY, so totalItems matches what is returned.
    assertThat(result.getTotalElements()).isEqualTo(3);
  }

  @Test
  void paging_slices_the_same_order_and_reports_the_total() {
    UserInfoEntity ada = user(7, "Ada");
    PlaylistEntity playlist = playlist("Road trip", ada, "2026-12-01T09:00:00Z");
    TrackEntity a = track("a", TrackStatus.READY);
    TrackEntity b = track("b", TrackStatus.READY);
    TrackEntity c = track("c", TrackStatus.READY);
    em.flush();
    add(playlist, a, "2026-12-01T10:00:00Z");
    add(playlist, b, "2026-12-01T10:01:00Z");
    add(playlist, c, "2026-12-01T10:02:00Z");
    em.flush();
    em.clear();

    Page<TrackEntity> second =
        playlistTrackRepository.findReadyTracks(
            playlist.getPlaylistId(), PageRequest.of(1, 2, Sort.unsorted()));

    assertThat(second.getContent()).extracting(TrackEntity::getTitle).containsExactly("c");
    assertThat(second.getTotalElements()).isEqualTo(3);
    assertThat(second.getTotalPages()).isEqualTo(2);
  }

  @Test
  void another_playlists_tracks_are_not_mixed_in() {
    UserInfoEntity ada = user(7, "Ada");
    PlaylistEntity mine = playlist("Mine", ada, "2026-12-01T09:00:00Z");
    PlaylistEntity other = playlist("Other", ada, "2026-12-01T09:00:00Z");
    TrackEntity inMine = track("in mine", TrackStatus.READY);
    TrackEntity inOther = track("in other", TrackStatus.READY);
    em.flush();
    add(mine, inMine, "2026-12-01T10:00:00Z");
    add(other, inOther, "2026-12-01T10:00:00Z");
    em.flush();
    em.clear();

    Page<TrackEntity> result =
        playlistTrackRepository.findReadyTracks(
            mine.getPlaylistId(), PageRequest.of(0, 10, Sort.unsorted()));

    assertThat(result.getContent()).extracting(TrackEntity::getTitle).containsExactly("in mine");
  }

  // ---------------------------------------------------------------- adding and removing

  @Test
  void adding_the_same_track_twice_keeps_one_entry_and_its_first_time() {
    PlaylistEntity playlist = playlist("Road trip", user(7, "Ada"), "2026-12-01T09:00:00Z");
    TrackEntity track = track("a", TrackStatus.READY);
    em.flush();

    int firstTime = add(playlist, track, "2026-12-01T10:00:00Z");
    Object addedAtBefore = addedAt(playlist, track);
    int secondTime = add(playlist, track, "2026-12-01T11:00:00Z");

    assertThat(firstTime).isEqualTo(1);
    assertThat(secondTime).isZero();
    assertThat(addedAt(playlist, track)).isEqualTo(addedAtBefore);
    assertThat(countEntries(playlist)).isEqualTo(1);
  }

  @Test
  void removing_reports_whether_an_entry_was_there_and_leaves_the_others() {
    PlaylistEntity playlist = playlist("Road trip", user(7, "Ada"), "2026-12-01T09:00:00Z");
    TrackEntity kept = track("kept", TrackStatus.READY);
    TrackEntity removed = track("removed", TrackStatus.READY);
    em.flush();
    add(playlist, kept, "2026-12-01T10:00:00Z");
    add(playlist, removed, "2026-12-01T10:00:00Z");

    assertThat(playlistTrackRepository.deleteEntry(playlist.getPlaylistId(), removed.getTrackId()))
        .isEqualTo(1);
    assertThat(playlistTrackRepository.deleteEntry(playlist.getPlaylistId(), removed.getTrackId()))
        .isZero();
    assertThat(playlistTrackRepository.deleteEntry(playlist.getPlaylistId(), 999_999L)).isZero();
    assertThat(countEntries(playlist)).isEqualTo(1);
  }

  @Test
  void deleting_a_playlists_entries_leaves_other_playlists_and_all_tracks_alone() {
    UserInfoEntity ada = user(7, "Ada");
    PlaylistEntity doomed = playlist("Doomed", ada, "2026-12-01T09:00:00Z");
    PlaylistEntity safe = playlist("Safe", ada, "2026-12-01T09:00:00Z");
    TrackEntity track = track("shared", TrackStatus.READY);
    em.flush();
    add(doomed, track, "2026-12-01T10:00:00Z");
    add(safe, track, "2026-12-01T10:00:00Z");

    int removed = playlistTrackRepository.deleteAllOfPlaylist(doomed.getPlaylistId());
    playlistRepository.deleteById(doomed.getPlaylistId());
    em.flush();
    em.clear();

    assertThat(removed).isEqualTo(1);
    assertThat(countEntries(safe)).isEqualTo(1);
    assertThat(playlistRepository.existsById(doomed.getPlaylistId())).isFalse();
    assertThat(em.find(TrackEntity.class, track.getTrackId())).isNotNull();
  }

  // ---------------------------------------------------------------- lists of playlists

  @Test
  void playlists_come_newest_first_with_the_id_as_tie_breaker() {
    UserInfoEntity ada = user(7, "Ada");
    playlist("oldest", ada, "2026-12-01T09:00:00Z");
    playlist("middle", ada, "2026-12-01T10:00:00Z");
    playlist("same time, lower id", ada, "2026-12-01T11:00:00Z");
    playlist("same time, higher id", ada, "2026-12-01T11:00:00Z");
    em.flush();
    em.clear();

    Page<PlaylistEntity> result = playlistRepository.findAll(PageRequest.of(0, 10, NEWEST_FIRST));

    assertThat(result.getContent())
        .extracting(PlaylistEntity::getTitle)
        .containsExactly("same time, higher id", "same time, lower id", "middle", "oldest");
    assertThat(result.getTotalElements()).isEqualTo(4);
    // The owner came with the page, so reading it needs no further query.
    assertThat(result.getContent().get(0).getUserInfo().getDisplayName()).isEqualTo("Ada");
  }

  @Test
  void a_users_playlists_are_only_theirs() {
    UserInfoEntity ada = user(7, "Ada");
    UserInfoEntity bo = user(9, "Bo");
    playlist("Ada 1", ada, "2026-12-01T09:00:00Z");
    playlist("Ada 2", ada, "2026-12-01T10:00:00Z");
    playlist("Bo 1", bo, "2026-12-01T11:00:00Z");
    em.flush();
    em.clear();

    Page<PlaylistEntity> result =
        playlistRepository.findByUserInfo_UserId(7L, PageRequest.of(0, 10, NEWEST_FIRST));

    assertThat(result.getContent())
        .extracting(PlaylistEntity::getTitle)
        .containsExactly("Ada 2", "Ada 1");
    assertThat(result.getTotalElements()).isEqualTo(2);
  }

  @Test
  void the_tracks_of_deleted_playlists_and_unknown_ids_return_empty_pages() {
    Page<TrackEntity> result =
        playlistTrackRepository.findReadyTracks(123_456L, PageRequest.of(0, 10, Sort.unsorted()));

    assertThat(result.getContent()).isEmpty();
    assertThat(result.getTotalElements()).isZero();
  }

  // ---------------------------------------------------------------- helpers

  private UserInfoEntity user(long id, String name) {
    return em.persist(
        new UserInfoEntity().setUserId(id).setUsername("user" + id).setDisplayName(name));
  }

  private TrackEntity track(String title, TrackStatus status) {
    return em.persist(new TrackEntity().setTitle(title).setTrackStatus(status));
  }

  private PlaylistEntity playlist(String title, UserInfoEntity owner, String createdAt) {
    PlaylistEntity playlist = em.persist(new PlaylistEntity().setTitle(title).setUserInfo(owner));
    em.flush();
    // created_at is set on insert, so pin it afterwards to control the order.
    em.getEntityManager()
        .createNativeQuery("UPDATE playlist SET created_at = :at WHERE playlist_id = :id")
        .setParameter("at", Timestamp.from(Instant.parse(createdAt)))
        .setParameter("id", playlist.getPlaylistId())
        .executeUpdate();
    return playlist;
  }

  private int add(PlaylistEntity playlist, TrackEntity track, String addedAt) {
    return playlistTrackRepository.addIfAbsent(
        playlist.getPlaylistId(), track.getTrackId(), Timestamp.from(Instant.parse(addedAt)));
  }

  private Object addedAt(PlaylistEntity playlist, TrackEntity track) {
    return em.getEntityManager()
        .createNativeQuery(
            "SELECT added_at FROM playlist_track WHERE playlist_id = :p AND track_id = :t")
        .setParameter("p", playlist.getPlaylistId())
        .setParameter("t", track.getTrackId())
        .getSingleResult();
  }

  private long countEntries(PlaylistEntity playlist) {
    List<?> rows =
        em.getEntityManager()
            .createNativeQuery("SELECT 1 FROM playlist_track WHERE playlist_id = :p")
            .setParameter("p", playlist.getPlaylistId())
            .getResultList();
    return rows.size();
  }
}
