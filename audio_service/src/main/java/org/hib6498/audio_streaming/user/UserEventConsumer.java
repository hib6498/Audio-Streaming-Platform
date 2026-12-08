package org.hib6498.audio_streaming.user;

import lombok.extern.slf4j.Slf4j;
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
  public void saveUserInfo(UserInfoEntity userInfo) {
    // The id only: the rest of the record is personal data and does not belong in a log.
    log.info("User event received | userId={}", userInfo.getUserId());
    userInfoRepository.save(userInfo);
  }
}
