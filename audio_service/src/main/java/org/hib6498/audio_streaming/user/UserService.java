package org.hib6498.audio_streaming.user;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.hib6498.audio_streaming.api.ApiPaths;
import org.hib6498.audio_streaming.exceptions.AuthUnavailableException;
import org.hib6498.audio_streaming.exceptions.ErrorCode;
import org.hib6498.audio_streaming.exceptions.ForbiddenException;
import org.hib6498.audio_streaming.exceptions.NotFoundException;
import org.hib6498.audio_streaming.exceptions.UnauthorizedAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;

/**
 * The public face of the {@code user} module. Other modules hold a user as an id and ask this class
 * what they need to know: whether the user exists, and how to show them ({@link UserRef}). The
 * replica entity and its repository never leave the module.
 *
 * <p>Only {@link #ensureKnown} and {@link #resolveKnown} can reach auth_service, and only for a
 * user the replica has never seen. When it cannot answer they throw {@link
 * AuthUnavailableException} (503, safe to retry) and change nothing. Everything else here reads the
 * replica alone, so browsing and playback do not depend on auth_service at all.
 */
@Service
public class UserService {
  private final UserDirectory directory;
  private final UserInfoRepository userInfoRepository;
  private final ApiPaths paths;

  public UserService(
      UserDirectory directory, UserInfoRepository userInfoRepository, ApiPaths paths) {
    this.directory = directory;
    this.userInfoRepository = userInfoRepository;
    this.paths = paths;
  }

  /**
   * The caller as a known user. The replica is asked first; a user it has never seen is fetched
   * from the directory and kept. Call this before opening a transaction: it may make an HTTP call.
   */
  public UserRef ensureKnown(Long userId) {
    if (Objects.isNull(userId)) throw new UnauthorizedAccessException("You are not logged in.");
    Optional<UserInfoEntity> user = userInfoRepository.findById(userId);
    if (user.isPresent()) return UserRef.from(user.get(), paths);

    UserSnapshot snapshot =
        directory.find(userId).orElseThrow(() -> new ForbiddenException("No user found"));
    return UserRef.from(keep(snapshot), paths);
  }

  /**
   * Of these ids, the ones that belong to a real user. Users the replica does not have yet are
   * fetched from the directory and kept; an id that the directory does not know is left out.
   */
  public Set<Long> resolveKnown(Collection<Long> ids) {
    Set<Long> known =
        userInfoRepository.findAllById(ids).stream()
            .map(UserInfoEntity::getUserId)
            .collect(Collectors.toCollection(HashSet::new));
    Set<Long> missing = new LinkedHashSet<>(ids);
    missing.removeAll(known);
    if (missing.isEmpty()) return known;

    for (UserSnapshot user : directory.findAll(missing)) {
      if (!missing.contains(user.userId())) continue; // only what was asked for is kept
      keep(user);
      known.add(user.userId());
    }
    return known;
  }

  /** How to show these users, from the replica only. An id with no user is simply absent. */
  public Map<Long, UserRef> refs(Collection<Long> ids) {
    if (ids.isEmpty()) return Map.of();
    Map<Long, UserRef> refs = new HashMap<>();
    for (UserInfoEntity user : userInfoRepository.findAllById(ids)) {
      refs.put(user.getUserId(), UserRef.from(user, paths));
    }
    return refs;
  }

  /** These users in the order of the ids, which is the order the search ranked them in. */
  public List<UserSearchResult> searchResults(List<Long> ids) {
    if (ids.isEmpty()) return List.of();
    Map<Long, UserInfoEntity> users =
        userInfoRepository.findAllById(ids).stream()
            .collect(Collectors.toMap(UserInfoEntity::getUserId, Function.identity()));
    return ids.stream()
        .map(users::get)
        .filter(Objects::nonNull)
        .map(user -> UserSearchResult.from(user, paths))
        .toList();
  }

  /** A user is unknown when the replica has no row for them. */
  public void requireExists(Long userId) {
    if (!userInfoRepository.existsById(userId)) {
      throw new NotFoundException(ErrorCode.USER_NOT_FOUND, "The user was not found.");
    }
  }

  /**
   * Stores a user the directory told us about. Two requests that both miss the same new user race
   * to insert it: the loser finds the row the winner wrote, which is just as good.
   */
  private UserInfoEntity keep(UserSnapshot snapshot) {
    try {
      return userInfoRepository.save(snapshot.toEntity());
    } catch (DataIntegrityViolationException raced) {
      return userInfoRepository.findById(snapshot.userId()).orElseThrow(() -> raced);
    }
  }

  public List<Long> idsAfter(long after, int limit) {
    return userInfoRepository.findIdsAfter(after, Limit.of(limit));
  }
}
