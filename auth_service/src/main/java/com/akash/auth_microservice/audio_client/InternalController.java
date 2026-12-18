package com.akash.auth_microservice.audio_client;

import com.akash.auth_microservice.exceptions.ApiExceptionHandler.FieldIssue;
import com.akash.auth_microservice.exceptions.ValidationFailedException;
import com.akash.auth_microservice.user.UserAccount;
import com.akash.auth_microservice.user.UserInfoDTO;
import com.akash.auth_microservice.user.UserLookupResult;
import com.akash.auth_microservice.user.UserPage;
import com.akash.auth_microservice.user.UserService;
import com.akash.auth_microservice.utils.JWTUtils.AccessToken;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Service-to-service endpoints (API contract, section 6). Not for browsers: the service token is
 * required for everything except the login, and a gateway should not route {@code /internal} at
 * all.
 */
@RestController
@RequestMapping("/internal")
public class InternalController {
  static final int MAX_LOOKUP_IDS = 100;
  static final int MAX_PAGE_SIZE = 100;

  private final ServiceAuthService serviceAuthService;
  private final UserService userService;

  public InternalController(ServiceAuthService serviceAuthService, UserService userService) {
    this.serviceAuthService = serviceAuthService;
    this.userService = userService;
  }

  @PostMapping("/service/login")
  public ClientLoginResponse login(
      @RequestBody ClientLoginRequest request, HttpServletRequest http) {
    AccessToken token =
        serviceAuthService.login(request.id(), request.secret(), http.getRemoteAddr());
    return new ClientLoginResponse(token.token(), token.expiresAt());
  }

  @GetMapping("/users/{id}")
  public UserInfoDTO user(@PathVariable Long id) {
    return info(userService.loadUserById(id));
  }

  /**
   * Every user, a page at a time, so a service can fill its copy of the users (API contract,
   * section 6). Ascending id order; the next page starts at {@code nextAfterId}.
   */
  @GetMapping("/users")
  public UserPageResponse users(
      @RequestParam(defaultValue = "0") long afterId,
      @RequestParam(defaultValue = "100") int limit) {
    List<FieldIssue> issues = new java.util.ArrayList<>();
    if (afterId < 0) issues.add(new FieldIssue("afterId", "must not be negative"));
    if (limit < 1 || limit > MAX_PAGE_SIZE) {
      issues.add(new FieldIssue("limit", "must be between 1 and " + MAX_PAGE_SIZE));
    }
    if (!issues.isEmpty()) throw new ValidationFailedException(issues);

    UserPage page = userService.loadUsersPage(afterId, limit);
    return new UserPageResponse(
        page.users().stream().map(InternalController::info).toList(), page.nextAfterId());
  }

  @PostMapping("/users/lookup")
  public ManyUsersResponse lookup(@RequestBody ManyUsersRequest request) {
    if (request.ids() == null
        || request.ids().isEmpty()
        || request.ids().size() > MAX_LOOKUP_IDS
        || request.ids().contains(null)) {
      throw new ValidationFailedException(
          List.of(
              new FieldIssue(
                  "ids", "must contain 1 to " + MAX_LOOKUP_IDS + " ids, none of them null")));
    }
    UserLookupResult result = userService.loadUsersByIds(request.ids());
    return new ManyUsersResponse(
        result.users().stream().map(InternalController::info).toList(), result.remaining());
  }

  /** The profile picture is no longer sent: avatars are addressed by user id. */
  private static UserInfoDTO info(UserAccount user) {
    return new UserInfoDTO(user.userId(), user.displayName(), user.username(), "");
  }

  public record ClientLoginRequest(String id, String secret) {}

  public record ClientLoginResponse(String accessToken, Instant expiresAt) {}

  public record ManyUsersRequest(List<Long> ids) {}

  public record ManyUsersResponse(List<UserInfoDTO> users, List<Long> remaining) {}

  public record UserPageResponse(List<UserInfoDTO> users, Long nextAfterId) {}
}
