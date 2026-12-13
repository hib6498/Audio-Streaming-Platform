package org.hib6498.audio_streaming.user;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.hib6498.audio_streaming.exceptions.AuthUnavailableException;

/**
 * The port through which the {@code user} module asks "who is this user?" of the system that owns
 * users (today auth_service). Written in business terms: no URL, no HTTP client and no token appear
 * here, so the answer could come from anywhere and a test can use a plain in-memory fake.
 *
 * <p>Every method may block on a network call, so call it with no database transaction open
 * (D-056). "Not found" is an empty result; "could not ask" is {@link AuthUnavailableException}.
 * Never mixed up: a user that does not exist is a normal answer, an outage is not.
 */
public interface UserDirectory {

  /** One user, or empty if the directory does not know them. */
  Optional<UserSnapshot> find(long userId);

  /** The users among these ids that exist. Ids that do not exist are simply absent. */
  List<UserSnapshot> findAll(Collection<Long> userIds);

  /**
   * Users with an id greater than {@code afterId}, in ascending id order, at most {@code limit} of
   * them. Used to fill the replica with users it never heard about.
   */
  Page list(long afterId, int limit);

  /** One page of {@link #list}; {@code nextAfterId} is null on the last page. */
  record Page(List<UserSnapshot> users, Long nextAfterId) {}
}
