package org.hib6498.audio_streaming.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.LongStream;
import org.hib6498.audio_streaming.exceptions.AuthUnavailableException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/**
 * How the adapter treats what auth_service does: an answer, a missing user, a slow or broken
 * service, a refused token. The HTTP exchange is played by {@link MockRestServiceServer}, so there
 * is no network; the token manager is a mock.
 */
class AuthServiceUserDirectoryTest {
  private static final String BASE = "http://auth.test/api/v1";
  private static final String ADA =
      "{\"userId\":7,\"displayName\":\"Ada\",\"username\":\"ada77\",\"profilePic\":\"\"}";
  private static final String BO =
      "{\"userId\":9,\"displayName\":\"Bo\",\"username\":\"bo9\",\"profilePic\":\"\"}";
  private static final String NOT_FOUND_PROBLEM =
      "{\"status\":404,\"code\":\"USER_NOT_FOUND\",\"title\":\"Not Found\"}";

  private MockRestServiceServer server;
  private TokenManager tokens;
  private AuthServiceUserDirectory directory;

  @BeforeEach
  void setUp() {
    RestClient.Builder builder = RestClient.builder().baseUrl(BASE);
    server = MockRestServiceServer.bindTo(builder).build();
    tokens = mock(TokenManager.class);
    when(tokens.getToken()).thenReturn("tok-1");
    AuthClientProperties properties =
        new AuthClientProperties(
            Duration.ofSeconds(2), Duration.ofSeconds(3), Duration.ZERO, Duration.ZERO);
    directory = new AuthServiceUserDirectory(builder.build(), tokens, properties);
  }

  private static org.springframework.test.web.client.ResponseCreator json(String body) {
    return withSuccess(body, MediaType.APPLICATION_JSON);
  }

  private void expectGetUser(long id, org.springframework.test.web.client.ResponseCreator answer) {
    server
        .expect(requestTo(BASE + "/internal/users/" + id))
        .andExpect(method(HttpMethod.GET))
        .andRespond(answer);
  }

  // ---------------------------------------------------------------- find

  @Test
  void a_user_is_fetched_with_the_service_token() {
    server
        .expect(requestTo(BASE + "/internal/users/7"))
        .andExpect(method(HttpMethod.GET))
        .andExpect(header("Authorization", "Bearer tok-1"))
        .andRespond(json(ADA));

    Optional<UserSnapshot> user = directory.find(7);

    assertThat(user).hasValueSatisfying(u -> assertThat(u.displayName()).isEqualTo("Ada"));
    server.verify();
  }

  @Test
  void a_404_that_says_user_not_found_is_an_answer_not_an_outage() {
    expectGetUser(
        404,
        withStatus(HttpStatus.NOT_FOUND)
            .contentType(MediaType.APPLICATION_PROBLEM_JSON)
            .body(NOT_FOUND_PROBLEM));

    assertThat(directory.find(404)).isEmpty();
    server.verify();
  }

  @Test
  void a_404_from_the_wrong_place_is_an_outage_and_is_not_tried_again() {
    // e.g. the base URL lacks /api/v1: every user would otherwise "not exist"
    expectGetUser(7, withStatus(HttpStatus.NOT_FOUND).body("<html>nothing here</html>"));

    assertThatThrownBy(() -> directory.find(7)).isInstanceOf(AuthUnavailableException.class);
    server.verify();
  }

  @Test
  void a_server_error_is_tried_once_more_and_the_second_answer_counts() {
    expectGetUser(7, withStatus(HttpStatus.INTERNAL_SERVER_ERROR));
    expectGetUser(7, json(ADA));

    assertThat(directory.find(7)).isPresent();
    server.verify();
  }

  @Test
  void two_server_errors_are_an_outage() {
    expectGetUser(7, withStatus(HttpStatus.BAD_GATEWAY));
    expectGetUser(7, withStatus(HttpStatus.SERVICE_UNAVAILABLE));

    assertThatThrownBy(() -> directory.find(7)).isInstanceOf(AuthUnavailableException.class);
    server.verify();
  }

  @Test
  void a_connection_that_fails_is_tried_once_more_then_is_an_outage() {
    expectGetUser(
        7,
        request -> {
          throw new IOException("Connection refused");
        });
    expectGetUser(
        7,
        request -> {
          throw new IOException("Read timed out");
        });

    assertThatThrownBy(() -> directory.find(7)).isInstanceOf(AuthUnavailableException.class);
    server.verify();
  }

  @Test
  void a_refused_service_token_is_replaced_and_the_call_repeated_at_once() {
    when(tokens.getToken()).thenReturn("tok-1", "tok-2");
    expectGetUser(7, withStatus(HttpStatus.UNAUTHORIZED));
    server
        .expect(requestTo(BASE + "/internal/users/7"))
        .andExpect(header("Authorization", "Bearer tok-2"))
        .andRespond(json(ADA));

    assertThat(directory.find(7)).isPresent();

    verify(tokens).rejected("tok-1");
    server.verify();
  }

  @Test
  void a_token_that_is_refused_twice_is_an_outage() {
    when(tokens.getToken()).thenReturn("tok-1", "tok-2");
    expectGetUser(7, withStatus(HttpStatus.UNAUTHORIZED));
    expectGetUser(7, withStatus(HttpStatus.UNAUTHORIZED));

    assertThatThrownBy(() -> directory.find(7)).isInstanceOf(AuthUnavailableException.class);
    server.verify();
  }

  @Test
  void any_other_client_error_is_a_configuration_problem_and_is_not_tried_again() {
    expectGetUser(7, withStatus(HttpStatus.FORBIDDEN));

    assertThatThrownBy(() -> directory.find(7)).isInstanceOf(AuthUnavailableException.class);
    server.verify();
  }

  @Test
  void a_200_with_no_user_in_it_is_not_taken_to_mean_no_such_user() {
    expectGetUser(7, withSuccess());

    assertThatThrownBy(() -> directory.find(7)).isInstanceOf(AuthUnavailableException.class);
  }

  @Test
  void a_user_record_that_cannot_be_stored_is_refused() {
    expectGetUser(
        7, json("{\"userId\":7,\"displayName\":\" \",\"username\":\"ada77\",\"profilePic\":\"\"}"));

    assertThatThrownBy(() -> directory.find(7)).isInstanceOf(AuthUnavailableException.class);
  }

  @Test
  void without_a_service_token_nothing_is_sent_and_the_outage_is_passed_on() {
    when(tokens.getToken()).thenThrow(new AuthUnavailableException("no token"));

    assertThatThrownBy(() -> directory.find(7)).isInstanceOf(AuthUnavailableException.class);

    server.verify(); // no request was expected, so none may have been made
  }

  // ---------------------------------------------------------------- findAll

  @Test
  void a_lookup_returns_the_users_that_exist_and_drops_the_rest() {
    server
        .expect(requestTo(BASE + "/internal/users/lookup"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(header("Authorization", "Bearer tok-1"))
        .andExpect(jsonPath("$.ids.length()").value(2))
        .andRespond(json("{\"users\":[" + BO + "],\"remaining\":[404]}"));

    List<UserSnapshot> found = directory.findAll(List.of(9L, 404L));

    assertThat(found).extracting(UserSnapshot::userId).containsExactly(9L);
    server.verify();
  }

  @Test
  void a_repeated_id_is_asked_for_once() {
    server
        .expect(requestTo(BASE + "/internal/users/lookup"))
        .andExpect(jsonPath("$.ids.length()").value(1))
        .andRespond(json("{\"users\":[" + ADA + "],\"remaining\":[]}"));

    assertThat(directory.findAll(List.of(7L, 7L, 7L))).hasSize(1);
    server.verify();
  }

  @Test
  void more_ids_than_auth_service_accepts_are_sent_in_several_calls() {
    List<Long> ids = LongStream.rangeClosed(1, 150).boxed().collect(Collectors.toList());
    server
        .expect(requestTo(BASE + "/internal/users/lookup"))
        .andExpect(jsonPath("$.ids.length()").value(AuthServiceUserDirectory.LOOKUP_LIMIT))
        .andRespond(json("{\"users\":[" + ADA + "],\"remaining\":[]}"));
    server
        .expect(requestTo(BASE + "/internal/users/lookup"))
        .andExpect(jsonPath("$.ids.length()").value(50))
        .andRespond(json("{\"users\":[" + BO + "],\"remaining\":[]}"));

    List<UserSnapshot> found = directory.findAll(ids);

    assertThat(found).extracting(UserSnapshot::userId).containsExactly(7L, 9L);
    server.verify();
  }

  @Test
  void a_lookup_of_no_ids_makes_no_call() {
    assertThat(directory.findAll(List.of())).isEmpty();

    verifyNoInteractions(tokens);
    server.verify();
  }

  @Test
  void a_lookup_that_fails_twice_is_an_outage() {
    for (int i = 0; i < 2; i++) {
      server
          .expect(requestTo(BASE + "/internal/users/lookup"))
          .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));
    }

    assertThatThrownBy(() -> directory.findAll(List.of(7L)))
        .isInstanceOf(AuthUnavailableException.class);
    server.verify();
  }

  @Test
  void records_that_cannot_be_stored_are_left_out_of_a_lookup() {
    server
        .expect(requestTo(BASE + "/internal/users/lookup"))
        .andRespond(
            json(
                "{\"users\":["
                    + ADA
                    + ",{\"userId\":null,\"displayName\":\"Ghost\"}],\"remaining\":[]}"));

    assertThat(directory.findAll(List.of(7L, 8L)))
        .extracting(UserSnapshot::userId)
        .containsExactly(7L);
  }

  // ---------------------------------------------------------------- list

  @Test
  void a_page_of_users_says_where_the_next_one_starts() {
    server
        .expect(requestTo(BASE + "/internal/users?afterId=0&limit=100"))
        .andExpect(method(HttpMethod.GET))
        .andExpect(header("Authorization", "Bearer tok-1"))
        .andRespond(json("{\"users\":[" + ADA + "," + BO + "],\"nextAfterId\":9}"));

    UserDirectory.Page page = directory.list(0, 100);

    assertThat(page.users()).extracting(UserSnapshot::userId).containsExactly(7L, 9L);
    assertThat(page.nextAfterId()).isEqualTo(9L);
    server.verify();
  }

  @Test
  void the_last_page_has_no_next() {
    server
        .expect(requestTo(BASE + "/internal/users?afterId=9&limit=100"))
        .andRespond(json("{\"users\":[],\"nextAfterId\":null}"));

    UserDirectory.Page page = directory.list(9, 100);

    assertThat(page.users()).isEmpty();
    assertThat(page.nextAfterId()).isNull();
  }

  @Test
  void a_page_that_fails_is_an_outage() {
    for (int i = 0; i < 2; i++) {
      server
          .expect(requestTo(BASE + "/internal/users?afterId=0&limit=10"))
          .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
    }

    assertThatThrownBy(() -> directory.list(0, 10)).isInstanceOf(AuthUnavailableException.class);
    verify(tokens, never()).rejected(org.mockito.ArgumentMatchers.any());
  }
}
