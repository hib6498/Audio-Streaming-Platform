package org.hib6498.audio_streaming.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.hib6498.audio_streaming.api.ApiPaths;
import org.hib6498.audio_streaming.exceptions.ApiException;
import org.hib6498.audio_streaming.exceptions.ErrorCode;
import org.hib6498.audio_streaming.exceptions.ForbiddenException;
import org.hib6498.audio_streaming.exceptions.UnauthorizedAccessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

/**
 * What the rest of the application may ask the user module. auth_service is replaced by a canned
 * answer, so there is no network; the repository is a mock.
 */
@ExtendWith(MockitoExtension.class)
class UserServiceTest {

  private static final String ADA_JSON =
      "{\"userId\":7,\"username\":\"ada77\",\"displayName\":\"Ada\",\"profilePic\":null}";
  private static final String BO_JSON =
      "{\"userId\":9,\"username\":\"bo9\",\"displayName\":\"Bo\",\"profilePic\":null}";

  @Mock UserInfoRepository userInfoRepository;

  private final AtomicInteger authCalls = new AtomicInteger();
  private String authAnswer = "{}";
  private UserService service;

  @BeforeEach
  void setUp() {
    WebClient authWebClient =
        WebClient.builder()
            .exchangeFunction(
                request -> {
                  authCalls.incrementAndGet();
                  // A null answer is a reply with no body at all, which reads as "no such user".
                  if (authAnswer == null) {
                    return Mono.just(ClientResponse.create(HttpStatus.OK).build());
                  }
                  return Mono.just(
                      ClientResponse.create(HttpStatus.OK)
                          .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                          .body(authAnswer)
                          .build());
                })
            .build();
    service = new UserService(authWebClient, userInfoRepository, new ApiPaths("/api/v1"));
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
    assertThat(authCalls.get()).isZero();
  }

  @Test
  void a_user_the_replica_has_never_seen_is_fetched_from_auth_service_and_kept() {
    authAnswer = ADA_JSON;
    when(userInfoRepository.findById(7L)).thenReturn(Optional.empty());
    when(userInfoRepository.save(any(UserInfoEntity.class)))
        .thenAnswer(call -> call.getArgument(0));

    UserRef ref = service.ensureKnown(7L);

    assertThat(ref.displayName()).isEqualTo("Ada");
    assertThat(authCalls.get()).isEqualTo(1);
    verify(userInfoRepository).save(any(UserInfoEntity.class));
  }

  @Test
  void a_caller_who_is_nobody_is_401() {
    assertThatThrownBy(() -> service.ensureKnown(null))
        .isInstanceOf(UnauthorizedAccessException.class);

    verifyNoInteractions(userInfoRepository);
  }

  @Test
  void a_user_auth_service_does_not_know_either_is_403() {
    authAnswer = null;
    when(userInfoRepository.findById(7L)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.ensureKnown(7L)).isInstanceOf(ForbiddenException.class);

    verify(userInfoRepository, never()).save(any());
  }

  // ---------------------------------------------------------------- resolveKnown

  @Test
  void ids_the_replica_has_are_known_and_auth_service_is_not_asked() {
    when(userInfoRepository.findAllById(any())).thenReturn(List.of(ada(), bo()));

    assertThat(service.resolveKnown(List.of(7L, 9L))).containsExactlyInAnyOrder(7L, 9L);
    assertThat(authCalls.get()).isZero();
  }

  @Test
  void ids_the_replica_lacks_are_fetched_kept_and_counted_as_known() {
    authAnswer = "{\"users\":[" + BO_JSON + "],\"remaining\":[]}";
    when(userInfoRepository.findAllById(any())).thenReturn(List.of(ada()));

    Set<Long> known = service.resolveKnown(List.of(7L, 9L, 404L));

    assertThat(known).containsExactlyInAnyOrder(7L, 9L); // 404 is not a user anywhere
    assertThat(authCalls.get()).isEqualTo(1);
    verify(userInfoRepository).saveAll(any());
  }

  @Test
  void a_repeated_id_does_not_cause_a_pointless_call_to_auth_service() {
    when(userInfoRepository.findAllById(any())).thenReturn(List.of(ada()));

    assertThat(service.resolveKnown(new ArrayList<>(List.of(7L, 7L)))).containsExactly(7L);
    assertThat(authCalls.get()).isZero();
  }

  // ---------------------------------------------------------------- refs and existence

  @Test
  void refs_show_users_from_the_replica_and_leave_out_the_username() {
    when(userInfoRepository.findAllById(any())).thenReturn(List.of(ada(), bo()));

    Map<Long, UserRef> refs = service.refs(Set.of(7L, 9L));

    assertThat(refs.get(7L)).isEqualTo(new UserRef(7L, "Ada", "/api/v1/users/7/avatar"));
    assertThat(refs.get(9L).displayName()).isEqualTo("Bo");
    assertThat(refs.toString()).doesNotContain("ada77");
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
  }
}
