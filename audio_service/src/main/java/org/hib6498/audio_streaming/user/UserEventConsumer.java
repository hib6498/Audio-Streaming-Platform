package org.hib6498.audio_streaming.user;

import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.slf4j.MDC;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.support.AmqpHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Service;

@Slf4j
@Service
public class UserEventConsumer {
  private final UserInfoRepository userInfoRepository;

  public UserEventConsumer(UserInfoRepository userInfoRepository) {
    this.userInfoRepository = userInfoRepository;
  }

  /**
   * The id of the request that caused the event (the sign-up in auth_service) comes with it as an
   * AMQP property; everything logged while the event is handled carries it.
   */
  @RabbitListener(queues = "user")
  public void saveUserInfo(
      UserProfileChanged event,
      @Header(name = AmqpHeaders.CORRELATION_ID, required = false) String correlationId) {
    if (correlationId != null) MDC.put("correlationId", correlationId);
    try {
      saveUserInfo(event);
    } finally {
      MDC.remove("correlationId");
    }
  }

  /** The event itself. Saving the same user again changes nothing, so a repeat is harmless. */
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
