package org.hib6498.audio_streaming.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.hib6498.audio_streaming.exceptions.AuthUnavailableException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

/** Filling the replica from the directory: what is added, what is left, and what stops it. */
@ExtendWith(MockitoExtension.class)
class UserBackfillTest {

  @Mock UserInfoRepository repository;

  private static UserInfoEntity stored(long id, String displayName) {
    return new UserInfoEntity().setUserId(id).setUsername("u" + id).setDisplayName(displayName);
  }

  private UserBackfill backfillOver(InMemoryUserDirectory directory, int pageSize) {
    return new UserBackfill(directory, repository, pageSize);
  }

  @Test
  void users_the_replica_lacks_are_added_and_users_it_has_are_left_alone() {
    InMemoryUserDirectory directory =
        new InMemoryUserDirectory()
            .with(1, "u1", "One")
            .with(2, "u2", "Two")
            .with(3, "u3", "Three");
    when(repository.findAllById(any())).thenReturn(List.of(stored(2, "Two")));

    UserBackfill.Result result = backfillOver(directory, 100).run();

    assertThat(result).isEqualTo(new UserBackfill.Result(3, 2, 0));
    verify(repository, org.mockito.Mockito.times(2)).save(any(UserInfoEntity.class));
  }

  @Test
  void a_display_name_that_differs_is_corrected() {
    InMemoryUserDirectory directory = new InMemoryUserDirectory().with(1, "u1", "One Renamed");
    UserInfoEntity old = stored(1, "One");
    when(repository.findAllById(any())).thenReturn(List.of(old));

    UserBackfill.Result result = backfillOver(directory, 100).run();

    assertThat(result).isEqualTo(new UserBackfill.Result(1, 0, 1));
    assertThat(old.getDisplayName()).isEqualTo("One Renamed");
    verify(repository).save(old);
  }

  @Test
  void every_page_is_walked_not_only_the_first() {
    InMemoryUserDirectory directory = new InMemoryUserDirectory();
    for (long id = 1; id <= 7; id++) directory.with(id, "u" + id, "User " + id);
    when(repository.findAllById(any())).thenReturn(List.of());

    UserBackfill.Result result = backfillOver(directory, 3).run();

    assertThat(result.seen()).isEqualTo(7);
    assertThat(result.added()).isEqualTo(7);
    assertThat(directory.calls()).isEqualTo(3); // 3 + 3 + 1
  }

  @Test
  void an_empty_directory_is_one_call_and_nothing_to_do() {
    InMemoryUserDirectory directory = new InMemoryUserDirectory();

    UserBackfill.Result result = backfillOver(directory, 100).run();

    assertThat(result).isEqualTo(new UserBackfill.Result(0, 0, 0));
    assertThat(directory.calls()).isEqualTo(1);
    verify(repository, never()).save(any());
  }

  @Test
  void a_row_written_by_someone_else_in_the_meantime_is_not_an_error() {
    InMemoryUserDirectory directory = new InMemoryUserDirectory().with(1, "u1", "One");
    when(repository.findAllById(any())).thenReturn(List.of());
    when(repository.save(any(UserInfoEntity.class)))
        .thenThrow(new DataIntegrityViolationException("duplicate key"));

    UserBackfill.Result result = backfillOver(directory, 100).run();

    assertThat(result).isEqualTo(new UserBackfill.Result(1, 0, 0));
  }

  @Test
  void an_outage_stops_the_run_with_the_outage() {
    InMemoryUserDirectory directory = new InMemoryUserDirectory().with(1, "u1", "One");
    directory.goDown();

    assertThatThrownBy(() -> backfillOver(directory, 100).run())
        .isInstanceOf(AuthUnavailableException.class);
    verify(repository, never()).save(any());
  }

  @Test
  void a_directory_whose_paging_does_not_advance_cannot_trap_the_run() {
    UserDirectory stuck =
        new UserDirectory() {
          @Override
          public Optional<UserSnapshot> find(long userId) {
            return Optional.empty();
          }

          @Override
          public List<UserSnapshot> findAll(Collection<Long> userIds) {
            return new ArrayList<>();
          }

          @Override
          public Page list(long afterId, int limit) {
            return new Page(List.of(), afterId); // "next" is where we already are
          }
        };

    assertThatThrownBy(() -> new UserBackfill(stuck, repository, 100).run())
        .isInstanceOf(AuthUnavailableException.class);
  }

  @Test
  void the_page_size_is_kept_within_what_auth_service_accepts() {
    InMemoryUserDirectory directory = new InMemoryUserDirectory();
    when(repository.findAllById(any())).thenReturn(List.of());
    for (long id = 1; id <= 101; id++) directory.with(id, "u" + id, "User " + id);

    UserBackfill.Result result = new UserBackfill(directory, repository, 5000).run();

    assertThat(result.seen()).isEqualTo(101);
    assertThat(directory.calls()).isEqualTo(2); // 100 + 1, not one call of 5000
  }
}
