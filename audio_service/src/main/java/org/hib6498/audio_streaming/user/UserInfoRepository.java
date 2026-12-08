package org.hib6498.audio_streaming.user;

import org.springframework.data.jpa.repository.JpaRepository;

/** Private to the {@code user} module. Other modules go through {@link UserService}. */
public interface UserInfoRepository extends JpaRepository<UserInfoEntity, Long> {}
