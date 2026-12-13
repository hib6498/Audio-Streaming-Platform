package org.hib6498.audio_streaming.user;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.hib6498.audio_streaming.exceptions.AuthUnavailableException;

/**
 * A {@link UserDirectory} for tests: users in a map, an outage on demand and a count of how often
 * it was asked. No network.
 */
class InMemoryUserDirectory implements UserDirectory {
  private final TreeMap<Long, UserSnapshot> users = new TreeMap<>();
  private final AtomicInteger calls = new AtomicInteger();
  private boolean down;

  InMemoryUserDirectory with(long id, String username, String displayName) {
    users.put(id, new UserSnapshot(id, displayName, username, ""));
    return this;
  }

  void goDown() {
    down = true;
  }

  int calls() {
    return calls.get();
  }

  private void ask() {
    calls.incrementAndGet();
    if (down) throw new AuthUnavailableException("auth_service is down (test)");
  }

  @Override
  public Optional<UserSnapshot> find(long userId) {
    ask();
    return Optional.ofNullable(users.get(userId));
  }

  @Override
  public List<UserSnapshot> findAll(Collection<Long> userIds) {
    ask();
    List<UserSnapshot> found = new ArrayList<>();
    for (Long id : userIds) {
      UserSnapshot user = users.get(id);
      if (user != null) found.add(user);
    }
    return found;
  }

  @Override
  public Page list(long afterId, int limit) {
    ask();
    List<UserSnapshot> page =
        users.tailMap(afterId, false).values().stream().limit(limit).toList();
    boolean more = users.tailMap(afterId, false).size() > limit;
    return new Page(page, more ? page.get(page.size() - 1).userId() : null);
  }
}
