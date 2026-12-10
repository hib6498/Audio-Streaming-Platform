package org.hib6498.audio_streaming.user;

import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Service;

@Slf4j
@Service
public class UserEventConsumer {
  private final UserInfoRepository userInfoRepository;

  public UserEventConsumer(UserInfoRepository userInfoRepository) {
    this.userInfoRepository = userInfoRepository;
  }

  @RabbitListener(queues = "user")
  public void saveUserInfo(UserProfileChanged event) {
    Integer version = event.schemaVersion();
    if (version != null && version > UserProfileChanged.SCHEMA_VERSION) {
      throw reject("unsupported schemaVersion " + version);
    }
    if (event.userId() == null || event.displayName() == null || event.displayName().isBlank()) {
      // It would never fit the table, so redelivery cannot help.
      throw reject("a user event needs userId and displayName");
    }

    // The id only: the rest of the record is personal data and does not belong in a log.
    log.info("User event received | userId={}", event.userId());
    userInfoRepository.save(
        new UserInfoEntity()
            .setUserId(event.userId())
            .setUsername(event.username())
            .setDisplayName(event.displayName()));
  }

  /** A message that can never succeed: don't requeue it, or it will loop forever. */
  private static AmqpRejectAndDontRequeueException reject(String reason) {
    log.error("Rejecting user event: {}", reason);
    return new AmqpRejectAndDontRequeueException(reason);
  }
}
