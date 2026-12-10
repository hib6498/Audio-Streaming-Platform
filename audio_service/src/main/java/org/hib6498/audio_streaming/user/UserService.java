package org.hib6498.audio_streaming.user;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.hib6498.audio_streaming.api.ApiPaths;
import org.hib6498.audio_streaming.exceptions.ErrorCode;
import org.hib6498.audio_streaming.exceptions.ForbiddenException;
import org.hib6498.audio_streaming.exceptions.NotFoundException;
import org.hib6498.audio_streaming.exceptions.UnauthorizedAccessException;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;

/**
 * The public face of the {@code user} module. Other modules hold a user as an id and ask this
 * class what they need to know: whether the user exists, and how to show them ({@link UserRef}).
 * The replica entity and its repository never leave the module.
 */
@Service
public class UserService {
  private final WebClient authWebClient;
  private final UserInfoRepository userInfoRepository;
  private final ApiPaths paths;

  public UserService(
      @Qualifier("authWebClient") WebClient authWebClient,
      UserInfoRepository userInfoRepository,
      ApiPaths paths) {
    this.authWebClient = authWebClient;
    this.userInfoRepository = userInfoRepository;
    this.paths = paths;
  }

  /**
   * The caller as a known user. The replica is asked first; a user it has never seen is fetched
   * from auth_service and kept. Call this before opening a transaction: it may make an HTTP call.
   */
  public UserRef ensureKnown(Long userId) {
    if (Objects.isNull(userId)) throw new UnauthorizedAccessException("You are not logged in.");
    Optional<UserInfoEntity> user = userInfoRepository.findById(userId);
    if (user.isPresent()) return UserRef.from(user.get(), paths);

    UserSnapshot requestedInfo = getUserInfoFromAuthService(userId);
    if (Objects.isNull(requestedInfo)) throw new ForbiddenException("No user found");

    return UserRef.from(userInfoRepository.save(requestedInfo.toEntity()), paths);
  }

  /**
   * Of these ids, the ones that belong to a real user. Users the replica does not have yet are
   * fetched from auth_service and kept; an id that auth_service does not know is left out.
   */
  public Set<Long> resolveKnown(Collection<Long> ids) {
    Set<Long> known =
        userInfoRepository.findAllById(ids).stream()
            .map(UserInfoEntity::getUserId)
            .collect(Collectors.toCollection(HashSet::new));
    Set<Long> missing = new LinkedHashSet<>(ids);
    missing.removeAll(known);
    if (missing.isEmpty()) return known;

    ManyUsersResponseDTO fetched = getManyUserInfoFromAuthService(new ArrayList<>(missing));
    userInfoRepository.saveAll(fetched.users().stream().map(UserSnapshot::toEntity).toList());
    fetched.users().forEach(user -> known.add(user.userId()));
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

  /** A user is unknown when the replica has no row for them (D-026). */
  public void requireExists(Long userId) {
    if (!userInfoRepository.existsById(userId)) {
      throw new NotFoundException(ErrorCode.USER_NOT_FOUND, "The user was not found.");
    }
  }

  public ManyUsersResponseDTO getManyUserInfoFromAuthService(List<Long> userIds) {
    return authWebClient
        .post()
        .uri("/internal/users/lookup")
        .bodyValue(Map.of("ids", userIds))
        .retrieve()
        .bodyToMono(ManyUsersResponseDTO.class)
        .block();
  }

  public UserSnapshot getUserInfoFromAuthService(Long userId) {
    Map<String, Long> pathParam = new HashMap<>(1);
    pathParam.put("id", userId);

    return authWebClient
        .get()
        .uri("/internal/users/{id}", pathParam)
        .retrieve()
        .bodyToMono(UserSnapshot.class)
        .block();
  }

  public record ManyUsersResponseDTO(List<UserSnapshot> users, List<Long> remaining) {}
}
