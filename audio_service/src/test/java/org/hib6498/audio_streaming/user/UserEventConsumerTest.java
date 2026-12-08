package org.hib6498.audio_streaming.user;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.Test;

class UserEventConsumerTest {

  private final UserInfoRepository repository = mock(UserInfoRepository.class);
  private final UserEventConsumer consumer = new UserEventConsumer(repository);

  @Test
  void a_user_event_is_kept_in_the_replica() {
    UserInfoEntity user = new UserInfoEntity().setUserId(7L).setDisplayName("Ada");

    consumer.saveUserInfo(user);

    verify(repository).save(user);
  }
}
