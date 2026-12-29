package org.hib6498.audio_streaming.user;

import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Private to the {@code user} module. Other modules go through {@link UserService}. */
public interface UserInfoRepository extends JpaRepository<UserInfoEntity, Long> {
  @Query("SELECT u.userId FROM UserInfoEntity u WHERE u.userId > :after ORDER BY u.userId")
  List<Long> findIdsAfter(@Param("after") long after, Limit limit);
}
