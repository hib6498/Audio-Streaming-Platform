package org.hib6498.auth_microservice.user;

import java.util.List;
import org.hib6498.auth_microservice.exceptions.ApiExceptionHandler.FieldIssue;
import org.hib6498.auth_microservice.exceptions.ValidationFailedException;
import org.hib6498.auth_microservice.ratelimit.AuthLimits;
import org.hib6498.auth_microservice.utils.ImageCaching;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/users")
public class UserController {
  private final UserService userService;
  private final ProfileService profileService;
  private final UserPaths paths;
  private final AuthLimits limits;

  public UserController(
      UserService userService, ProfileService profileService, UserPaths paths, AuthLimits limits) {
    this.limits = limits;
    this.userService = userService;
    this.profileService = profileService;
    this.paths = paths;
  }

  @GetMapping("/me")
  public MeResponse me(@AuthenticationPrincipal AuthenticatedUser principal) {
    return meOf(
        userService.loadUserById(principal.userId()),
        profileService.descriptionOf(principal.userId()));
  }

  @PatchMapping("/me")
  public MeResponse updateMe(
      @RequestBody PatchProfileRequest patch,
      @AuthenticationPrincipal AuthenticatedUser principal) {
    if (!patch.hasDescription()) {
      throw new ValidationFailedException(
          List.of(new FieldIssue("body", "at least one of description is required")));
    }
    String description = profileService.updateDescription(principal.userId(), patch.description());
    return meOf(userService.loadUserById(principal.userId()), description);
  }

  @PutMapping(path = "/me/avatar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  public ResponseEntity<Void> replaceAvatar(
      @RequestPart(value = "file", required = false) MultipartFile file,
      @AuthenticationPrincipal AuthenticatedUser principal) {
    limits.imageUpload(principal.userId());
    profileService.replaceAvatar(principal.userId(), file);
    return ResponseEntity.noContent().build();
  }

  @GetMapping("/{userId}")
  public PublicUserResponse user(@PathVariable Long userId) {
    UserAccount user = userService.loadUserById(userId);
    return new PublicUserResponse(
        user.userId(),
        user.displayName(),
        profileService.descriptionOf(userId),
        paths.avatar(userId));
  }

  @GetMapping("/{userId}/avatar")
  public ResponseEntity<Resource> avatar(
      @PathVariable Long userId, @RequestHeader HttpHeaders requestHeaders) {
    ProfileService.Avatar avatar = profileService.avatarOf(userId); // 404 if unknown
    if (ImageCaching.notModified(requestHeaders, avatar.etag())) {
      return ImageCaching.notModifiedResponse(avatar.etag(), true);
    }
    return ImageCaching.ok(avatar.etag(), true, avatar.served());
  }

  private MeResponse meOf(UserAccount user, String description) {
    return new MeResponse(
        user.userId(),
        user.username(),
        user.email(),
        user.displayName(),
        description,
        paths.avatar(user.userId()));
  }

  public record MeResponse(
      Long userId,
      String username,
      String email,
      String displayName,
      String description,
      String avatarUrl) {}

  public record PublicUserResponse(
      Long userId, String displayName, String description, String avatarUrl) {}

  /** Absent means "leave alone"; present as null means "clear". */
  public static class PatchProfileRequest {
    private boolean descriptionSet;
    private String description;

    public void setDescription(String description) {
      this.description = description;
      this.descriptionSet = true;
    }

    public boolean hasDescription() {
      return descriptionSet;
    }

    public String description() {
      return description;
    }
  }
}
