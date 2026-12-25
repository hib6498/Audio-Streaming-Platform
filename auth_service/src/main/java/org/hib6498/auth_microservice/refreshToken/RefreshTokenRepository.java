package org.hib6498.auth_microservice.refreshToken;

import java.sql.Timestamp;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface RefreshTokenRepository extends JpaRepository<RefreshToken, String> {

  /**
   * Uses the token up, once. Returns 1 for the one caller that got there first and 0 for everyone
   * else (already used, or expired), so two refreshes at the same moment cannot both succeed.
   */
  @Modifying
  @Query(
      "UPDATE RefreshToken t SET t.revoked = true "
          + "WHERE t.tokenHash = :hash AND t.revoked = false AND t.expiresAt > :now")
  int consume(@Param("hash") String hash, @Param("now") Timestamp now);

  @Modifying
  @Query("DELETE FROM RefreshToken t WHERE t.expiresAt < :now OR t.revoked = true")
  int deleteUnusable(@Param("now") Timestamp now);
}
