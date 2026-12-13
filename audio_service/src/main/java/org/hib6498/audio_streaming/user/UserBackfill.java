package org.hib6498.audio_streaming.user;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import lombok.extern.slf4j.Slf4j;
import org.hib6498.audio_streaming.exceptions.AuthUnavailableException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

/**
 * Fills the replica with users it never heard about. A user event sent before audio_service had
 * declared its queue is dropped by the broker (an exchange with no queue bound discards messages,
 * D-009), so a replica can be missing users for good. This walks the directory page by page and
 * stores what is missing.
 *
 * <p>It is safe to run at any time and any number of times: a user that is already stored is left
 * alone (or has its display name corrected), and a row written by someone else in the meantime is
 * not an error. It makes network calls and no transaction is open while it does (D-056); each row
 * is saved on its own.
 */
@Slf4j
@Component
public class UserBackfill {
  /** auth_service's page limit (API contract, section 6). */
  static final int MAX_PAGE_SIZE = 100;

  private final UserDirectory directory;
  private final UserInfoRepository userInfoRepository;
  private final int pageSize;

  public UserBackfill(
      UserDirectory directory,
      UserInfoRepository userInfoRepository,
      @Value("${users.backfill.page-size:100}") int pageSize) {
    this.directory = directory;
    this.userInfoRepository = userInfoRepository;
    this.pageSize = Math.max(1, Math.min(MAX_PAGE_SIZE, pageSize));
  }

  /** What one run did. */
  public record Result(int seen, int added, int corrected) {}

  /** Walks the whole directory. Throws {@link AuthUnavailableException} if it cannot be read. */
  public Result run() {
    long afterId = 0;
    int seen = 0;
    int added = 0;
    int corrected = 0;
    while (true) {
      UserDirectory.Page page = directory.list(afterId, pageSize);
      List<UserSnapshot> users = page.users();
      Map<Long, UserInfoEntity> stored = stored(users);
      for (UserSnapshot user : users) {
        UserInfoEntity have = stored.get(user.userId());
        if (have == null) {
          if (insert(user)) added++;
        } else if (!Objects.equals(have.getDisplayName(), user.displayName())) {
          userInfoRepository.save(have.setDisplayName(user.displayName()));
          corrected++;
        }
      }
      seen += users.size();

      Long next = page.nextAfterId();
      if (next == null) break;
      if (next <= afterId) {
        // a directory that does not move forward would keep this loop running for ever
        throw new AuthUnavailableException("auth_service's user paging does not advance.");
      }
      afterId = next;
    }
    return new Result(seen, added, corrected);
  }

  private Map<Long, UserInfoEntity> stored(List<UserSnapshot> users) {
    Map<Long, UserInfoEntity> byId = new HashMap<>();
    if (users.isEmpty()) return byId;
    List<Long> ids = users.stream().map(UserSnapshot::userId).toList();
    for (UserInfoEntity user : userInfoRepository.findAllById(ids)) {
      byId.put(user.getUserId(), user);
    }
    return byId;
  }

  /** True if this call wrote the row; false if another writer got there first. */
  private boolean insert(UserSnapshot user) {
    try {
      userInfoRepository.save(user.toEntity());
      return true;
    } catch (DataIntegrityViolationException raced) {
      log.debug("User {} was stored by someone else while the backfill ran", user.userId());
      return false;
    }
  }
}
