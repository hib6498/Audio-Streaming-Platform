package org.hib6498.audio_streaming.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;

class UserEventConsumerTest {

  private final UserInfoRepository repository = mock(UserInfoRepository.class);
  private final UserEventConsumer consumer = new UserEventConsumer(repository);

  @Test
  void a_user_event_is_kept_in_the_replica() {
    consumer.saveUserInfo(new UserProfileChanged(1, 7L, "ada77", "Ada"));

    ArgumentCaptor<UserInfoEntity> saved = ArgumentCaptor.forClass(UserInfoEntity.class);
    verify(repository).save(saved.capture());
    assertThat(saved.getValue().getUserId()).isEqualTo(7L);
    assertThat(saved.getValue().getUsername()).isEqualTo("ada77");
    assertThat(saved.getValue().getDisplayName()).isEqualTo("Ada");
  }

  @Test
  void an_event_without_a_version_is_version_one() {
    consumer.saveUserInfo(new UserProfileChanged(null, 7L, "ada77", "Ada"));

    verify(repository).save(any(UserInfoEntity.class));
  }

  @Test
  void an_event_from_a_newer_schema_is_rejected_not_guessed_at() {
    assertThatThrownBy(() -> consumer.saveUserInfo(new UserProfileChanged(2, 7L, "ada77", "Ada")))
        .isInstanceOf(AmqpRejectAndDontRequeueException.class);

    verify(repository, never()).save(any());
  }

  @Test
  void an_event_that_could_never_be_stored_is_rejected_without_requeue() {
    assertThatThrownBy(() -> consumer.saveUserInfo(new UserProfileChanged(1, null, "a", "Ada")))
        .isInstanceOf(AmqpRejectAndDontRequeueException.class);
    assertThatThrownBy(() -> consumer.saveUserInfo(new UserProfileChanged(1, 7L, "a", " ")))
        .isInstanceOf(AmqpRejectAndDontRequeueException.class);
    assertThatThrownBy(() -> consumer.saveUserInfo(new UserProfileChanged(1, 7L, "a", null)))
        .isInstanceOf(AmqpRejectAndDontRequeueException.class);

    verify(repository, never()).save(any());
  }

  @Test
  void the_correlation_id_is_in_the_logging_context_while_the_event_is_handled() {
    org.mockito.Mockito.doAnswer(
            call -> {
              org.assertj.core.api.Assertions.assertThat(org.slf4j.MDC.get("correlationId"))
                  .isEqualTo("signup-1");
              return call.getArgument(0);
            })
        .when(repository)
        .save(org.mockito.ArgumentMatchers.any());

    consumer.saveUserInfo(new UserProfileChanged(1, 7L, "ada77", "Ada"), "signup-1");

    org.mockito.Mockito.verify(repository).save(org.mockito.ArgumentMatchers.any());
    org.assertj.core.api.Assertions.assertThat(org.slf4j.MDC.get("correlationId")).isNull();
  }
}
