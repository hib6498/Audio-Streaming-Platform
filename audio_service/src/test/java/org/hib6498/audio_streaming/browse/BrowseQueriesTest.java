package org.hib6498.audio_streaming.browse;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Instant;
import org.hib6498.audio_streaming.playlist.PlaylistEntity;
import org.hib6498.audio_streaming.playlist.PlaylistTrackEntity;
import org.hib6498.audio_streaming.playlist.PlaylistTrackKey;
import org.hib6498.audio_streaming.track.TrackEntity;
import org.hib6498.audio_streaming.track.TrackRole;
import org.hib6498.audio_streaming.track.domain.TrackStatus;
import org.hib6498.audio_streaming.track.TrackUserEntity;
import org.hib6498.audio_streaming.user.UserInfoEntity;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Runs the two cross-module queries against a real PostgreSQL, with the schema built by Flyway:
 * who counts as an artist and in what order, and the READY tracks of a playlist in the order they
 * were added. Needs Docker.
 */
@DataJpaTest
@Import(BrowseQueries.class)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
@TestPropertySource(properties = "spring.jpa.hibernate.ddl-auto=validate")
class BrowseQueriesTest {

  @Container @ServiceConnection
  static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:18.4-bookworm");

  @Autowired TestEntityManager em;
  @Autowired BrowseQueries queries;

  // ---------------------------------------------------------------- GET /artists

  @Test
  void an_artist_is_an_owner_or_a_featured_artist_on_a_ready_track_and_nobody_else() {
    UserInfoEntity ada = user(7, "Ada");
    UserInfoEntity bo = user(9, "Bo");
    UserInfoEntity cy = user(11, "Cy");
    UserInfoEntity dee = user(13, "Dee");
    user(15, "Eve"); // has never made or featured on anything
    track("ready, Ada owns, Bo featured", TrackStatus.READY, ada, bo);
    track("encoding, Cy owns", TrackStatus.ENCODING, cy);
    track("failed, Dee owns", TrackStatus.FAILED, dee);
    em.flush();
    em.clear();

    Page<Long> result = queries.artistIds(PageRequest.of(0, 10));

    assertThat(result.getContent()).containsExactly(7L, 9L); // Ada, Bo
    assertThat(result.getTotalElements()).isEqualTo(2);
  }

  @Test
  void a_user_with_many_ready_tracks_is_listed_once_and_ties_go_by_id() {
    UserInfoEntity first = user(7, "Same");
    UserInfoEntity second = user(5, "Same");
    UserInfoEntity zed = user(3, "Zed");
    track("one", TrackStatus.READY, first, zed);
    track("two", TrackStatus.READY, first, zed);
    track("three", TrackStatus.READY, second);
    em.flush();
    em.clear();

    Page<Long> result = queries.artistIds(PageRequest.of(0, 10));

    assertThat(result.getContent()).containsExactly(5L, 7L, 3L);
    assertThat(result.getTotalElements()).isEqualTo(3);
  }

  @Test
  void the_artist_list_pages_in_the_same_order_and_reports_the_total() {
    UserInfoEntity ada = user(7, "Ada");
    UserInfoEntity bo = user(9, "Bo");
    UserInfoEntity cy = user(11, "Cy");
    track("t", TrackStatus.READY, ada, bo, cy);
    em.flush();
    em.clear();

    Page<Long> second = queries.artistIds(PageRequest.of(1, 2));

    assertThat(second.getContent()).containsExactly(11L);
    assertThat(second.getTotalElements()).isEqualTo(3);
    assertThat(second.getTotalPages()).isEqualTo(2);
  }

  // ---------------------------------------------------------------- GET /playlists/{id}/tracks

  @Test
  void tracks_come_in_the_order_they_were_added_then_by_id_and_only_ready_ones_count() {
    UserInfoEntity ada = user(7, "Ada");
    PlaylistEntity playlist = playlist("Road trip", ada);
    TrackEntity first = track("first added", TrackStatus.READY, ada);
    TrackEntity second = track("second added, same time as third", TrackStatus.READY, ada);
    TrackEntity third = track("third added, same time as second", TrackStatus.READY, ada);
    TrackEntity encoding = track("still encoding", TrackStatus.ENCODING, ada);
    TrackEntity failed = track("failed", TrackStatus.FAILED, ada);
    em.flush();

    // Inserted out of id order on purpose: the order has to come from added_at.
    add(playlist, third, "2026-12-01T10:00:00Z");
    add(playlist, second, "2026-12-01T10:00:00Z");
    add(playlist, first, "2026-12-01T09:30:00Z");
    add(playlist, encoding, "2026-12-01T09:00:00Z");
    add(playlist, failed, "2026-12-01T09:10:00Z");
    em.flush();
    em.clear();

    Page<Long> result =
        queries.readyTrackIdsOfPlaylist(playlist.getPlaylistId(), PageRequest.of(0, 10));

    assertThat(result.getContent())
        .containsExactly(first.getTrackId(), second.getTrackId(), third.getTrackId());
    // The count skips the tracks that are not READY, so totalItems matches what is returned.
    assertThat(result.getTotalElements()).isEqualTo(3);
  }

  @Test
  void the_playlist_tracks_page_slices_the_same_order_and_reports_the_total() {
    UserInfoEntity ada = user(7, "Ada");
    PlaylistEntity playlist = playlist("Road trip", ada);
    TrackEntity a = track("a", TrackStatus.READY, ada);
    TrackEntity b = track("b", TrackStatus.READY, ada);
    TrackEntity c = track("c", TrackStatus.READY, ada);
    em.flush();
    add(playlist, a, "2026-12-01T10:00:00Z");
    add(playlist, b, "2026-12-01T10:01:00Z");
    add(playlist, c, "2026-12-01T10:02:00Z");
    em.flush();
    em.clear();

    Page<Long> second =
        queries.readyTrackIdsOfPlaylist(playlist.getPlaylistId(), PageRequest.of(1, 2));

    assertThat(second.getContent()).containsExactly(c.getTrackId());
    assertThat(second.getTotalElements()).isEqualTo(3);
    assertThat(second.getTotalPages()).isEqualTo(2);
  }

  @Test
  void another_playlists_tracks_are_not_mixed_in() {
    UserInfoEntity ada = user(7, "Ada");
    PlaylistEntity mine = playlist("Mine", ada);
    PlaylistEntity other = playlist("Other", ada);
    TrackEntity inMine = track("in mine", TrackStatus.READY, ada);
    TrackEntity inOther = track("in other", TrackStatus.READY, ada);
    em.flush();
    add(mine, inMine, "2026-12-01T10:00:00Z");
    add(other, inOther, "2026-12-01T10:00:00Z");
    em.flush();
    em.clear();

    Page<Long> result =
        queries.readyTrackIdsOfPlaylist(mine.getPlaylistId(), PageRequest.of(0, 10));

    assertThat(result.getContent()).containsExactly(inMine.getTrackId());
  }

  @Test
  void unknown_playlists_return_empty_pages() {
    Page<Long> result = queries.readyTrackIdsOfPlaylist(123_456L, PageRequest.of(0, 10));

    assertThat(result.getContent()).isEmpty();
    assertThat(result.getTotalElements()).isZero();
  }

  // ---------------------------------------------------------------- helpers

  private UserInfoEntity user(long id, String name) {
    return em.persist(
        new UserInfoEntity().setUserId(id).setUsername("user" + id).setDisplayName(name));
  }

  private TrackEntity track(
      String title, TrackStatus status, UserInfoEntity owner, UserInfoEntity... featured) {
    TrackEntity track = em.persist(new TrackEntity().setTitle(title).setTrackStatus(status));
    em.persist(TrackUserEntity.of(track, owner.getUserId(), TrackRole.OWNER));
    for (UserInfoEntity user : featured) {
      em.persist(TrackUserEntity.of(track, user.getUserId(), TrackRole.FEATURE));
    }
    return track;
  }

  private PlaylistEntity playlist(String title, UserInfoEntity owner) {
    return em.persist(new PlaylistEntity().setTitle(title).setOwnerId(owner.getUserId()));
  }

  private void add(PlaylistEntity playlist, TrackEntity track, String addedAt) {
    em.persist(
        new PlaylistTrackEntity()
            .setKey(
                new PlaylistTrackKey()
                    .setPlaylistId(playlist.getPlaylistId())
                    .setTrackId(track.getTrackId()))
            .setPlaylist(playlist)
            .setAddedAt(Timestamp.from(Instant.parse(addedAt))));
  }
}
