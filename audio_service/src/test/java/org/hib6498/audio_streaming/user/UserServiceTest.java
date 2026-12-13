package org.hib6498.audio_streaming.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.hib6498.audio_streaming.api.ApiPaths;
import org.hib6498.audio_streaming.exceptions.ApiException;
import org.hib6498.audio_streaming.exceptions.AuthUnavailableException;
import org.hib6498.audio_streaming.exceptions.ErrorCode;
import org.hib6498.audio_streaming.exceptions.ForbiddenException;
import org.hib6498.audio_streaming.exceptions.UnauthorizedAccessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

/**
 * What the rest of the application may ask the user module. auth_service is replaced by an
 * in-memory directory, so there is no network; the repository is a mock.
 */
@ExtendWith(MockitoExtension.class)
class UserServiceTest {

  @Mock UserInfoRepository userInfoRepository;

  private InMemoryUserDirectory directory;
  private UserService service;

  @BeforeEach
  void setUp() {
    directory = new InMemoryUserDirectory().with(7L, "ada77", "Ada").with(9L, "bo9", "Bo");
    service = new UserService(directory, userInfoRepository, new ApiPaths("/api/v1"));
  }

  private static UserInfoEntity ada() {
    return new UserInfoEntity().setUserId(7L).setUsername("ada77").setDisplayName("Ada");
  }

  private static UserInfoEntity bo() {
    return new UserInfoEntity().setUserId(9L).setUsername("bo9").setDisplayName("Bo");
  }

  // ---------------------------------------------------------------- ensureKnown

  @Test
  void a_user_the_replica_has_is_returned_without_asking_auth_service() {
    when(userInfoRepository.findById(7L)).thenReturn(Optional.of(ada()));

    UserRef ref = service.ensureKnown(7L);

    assertThat(ref).isEqualTo(new UserRef(7L, "Ada", "/api/v1/users/7/avatar"));
    assertThat(directory.calls()).isZero();
  }

  @Test
  void a_user_the_replica_has_never_seen_is_fetched_from_the_directory_and_kept() {
    when(userInfoRepository.findById(7L)).thenReturn(Optional.empty());
    when(userInfoRepository.save(any(UserInfoEntity.class)))
        .thenAnswer(call -> call.getArgument(0));

    UserRef ref = service.ensureKnown(7L);

    assertThat(ref.displayName()).isEqualTo("Ada");
    assertThat(directory.calls()).isEqualTo(1);
    verify(userInfoRepository).save(any(UserInfoEntity.class));
  }

  @Test
  void a_caller_who_is_nobody_is_401() {
    assertThatThrownBy(() -> service.ensureKnown(null))
        .isInstanceOf(UnauthorizedAccessException.class);

    verifyNoInteractions(userInfoRepository);
  }

  @Test
  void a_user_the_directory_does_not_know_either_is_403_and_nothing_is_stored() {
    when(userInfoRepository.findById(404L)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.ensureKnown(404L)).isInstanceOf(ForbiddenException.class);

    verify(userInfoRepository, never()).save(any());
  }

  @Test
  void when_the_directory_is_down_a_new_user_is_an_outage_not_a_403_or_a_500() {
    directory.goDown();
    when(userInfoRepository.findById(7L)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.ensureKnown(7L))
        .isInstanceOfSatisfying(
            AuthUnavailableException.class,
            e -> assertThat(e.getCode()).isEqualTo(ErrorCode.AUTH_UNAVAILABLE));

    verify(userInfoRepository, never()).save(any());
  }

  @Test
  void when_the_directory_is_down_a_user_the_replica_has_still_works() {
    directory.goDown();
    when(userInfoRepository.findById(7L)).thenReturn(Optional.of(ada()));

    assertThat(service.ensureKnown(7L).displayName()).isEqualTo("Ada");
    assertThat(directory.calls()).isZero();
  }

  @Test
  void two_requests_that_miss_the_same_user_at_once_both_succeed() {
    UserInfoEntity written = ada();
    when(userInfoRepository.findById(7L))
        .thenReturn(Optional.empty()) // the replica has not got them yet...
        .thenReturn(Optional.of(written)); // ...but the other request has just written them
    when(userInfoRepository.save(any(UserInfoEntity.class)))
        .thenThrow(new DataIntegrityViolationException("duplicate key"));

    assertThat(service.ensureKnown(7L).displayName()).isEqualTo("Ada");
  }

  // ---------------------------------------------------------------- resolveKnown

  @Test
  void ids_the_replica_has_are_known_and_the_directory_is_not_asked() {
    when(userInfoRepository.findAllById(any())).thenReturn(List.of(ada(), bo()));

    assertThat(service.resolveKnown(List.of(7L, 9L))).containsExactlyInAnyOrder(7L, 9L);
    assertThat(directory.calls()).isZero();
  }

  @Test
  void ids_the_replica_lacks_are_fetched_kept_and_counted_as_known() {
    when(userInfoRepository.findAllById(any())).thenReturn(List.of(ada()));
    when(userInfoRepository.save(any(UserInfoEntity.class)))
        .thenAnswer(call -> call.getArgument(0));

    Set<Long> known = service.resolveKnown(List.of(7L, 9L, 404L));

    assertThat(known).containsExactlyInAnyOrder(7L, 9L); // 404 is not a user anywhere
    assertThat(directory.calls()).isEqualTo(1);
    verify(userInfoRepository, times(1)).save(any(UserInfoEntity.class)); // only Bo
  }

  @Test
  void a_repeated_id_does_not_cause_a_pointless_call_to_the_directory() {
    when(userInfoRepository.findAllById(any())).thenReturn(List.of(ada()));

    assertThat(service.resolveKnown(new ArrayList<>(List.of(7L, 7L)))).containsExactly(7L);
    assertThat(directory.calls()).isZero();
  }

  @Test
  void when_the_directory_is_down_unknown_ids_are_an_outage() {
    directory.goDown();
    when(userInfoRepository.findAllById(any())).thenReturn(List.of(ada()));

    assertThatThrownBy(() -> service.resolveKnown(List.of(7L, 9L)))
        .isInstanceOf(AuthUnavailableException.class);

    verify(userInfoRepository, never()).save(any());
  }

  // ---------------------------------------------------------------- refs and existence

  @Test
  void refs_show_users_from_the_replica_and_leave_out_the_username() {
    when(userInfoRepository.findAllById(any())).thenReturn(List.of(ada(), bo()));

    Map<Long, UserRef> refs = service.refs(Set.of(7L, 9L));

    assertThat(refs.get(7L)).isEqualTo(new UserRef(7L, "Ada", "/api/v1/users/7/avatar"));
    assertThat(refs.get(9L).displayName()).isEqualTo("Bo");
    assertThat(refs.toString()).doesNotContain("ada77");
    assertThat(directory.calls()).isZero();
  }

  @Test
  void refs_of_no_ids_ask_nobody() {
    assertThat(service.refs(Set.of())).isEmpty();

    verifyNoInteractions(userInfoRepository);
  }

  @Test
  void an_unknown_user_does_not_exist_as_404_user_not_found() {
    when(userInfoRepository.existsById(7L)).thenReturn(false);
    when(userInfoRepository.existsById(9L)).thenReturn(true);

    assertThatThrownBy(() -> service.requireExists(7L))
        .isInstanceOfSatisfying(
            ApiException.class, e -> assertThat(e.getCode()).isEqualTo(ErrorCode.USER_NOT_FOUND));
    service.requireExists(9L);
    assertThat(directory.calls()).isZero();
  }
}
