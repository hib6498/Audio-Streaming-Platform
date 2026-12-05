package com.akash.auth_microservice.user;

import com.akash.auth_microservice.exceptions.ApiExceptionHandler.FieldIssue;
import com.akash.auth_microservice.exceptions.ValidationFailedException;
import java.util.List;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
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

  public UserController(UserService userService, ProfileService profileService, UserPaths paths) {
    this.userService = userService;
    this.profileService = profileService;
    this.paths = paths;
  }

  @GetMapping("/me")
  public MeResponse me(@AuthenticationPrincipal User user) {
    return meOf(user, profileService.descriptionOf(user.getUserId()));
  }

  @PatchMapping("/me")
  public MeResponse updateMe(
      @RequestBody PatchProfileRequest patch, @AuthenticationPrincipal User user) {
    if (!patch.hasDescription()) {
      throw new ValidationFailedException(
          List.of(new FieldIssue("body", "at least one of description is required")));
    }
    return meOf(user, profileService.updateDescription(user, patch.description()));
  }

  @PutMapping(path = "/me/avatar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  public ResponseEntity<Void> replaceAvatar(
      @RequestPart(value = "file", required = false) MultipartFile file,
      @AuthenticationPrincipal User user) {
    profileService.replaceAvatar(user, file);
    return ResponseEntity.noContent().build();
  }

  @GetMapping("/{userId}")
  public PublicUserResponse user(@PathVariable Long userId) {
    User user = userService.loadUserById(userId);
    return new PublicUserResponse(
        user.getUserId(),
        user.getDisplayName(),
        profileService.descriptionOf(userId),
        paths.avatar(userId));
  }

  @GetMapping("/{userId}/avatar")
  public ResponseEntity<Resource> avatar(@PathVariable Long userId) {
    ProfileService.Avatar avatar = profileService.avatarOf(userId);
    return ResponseEntity.ok().contentType(avatar.contentType()).body(avatar.resource());
  }

  private MeResponse meOf(User user, String description) {
    return new MeResponse(
        user.getUserId(),
        user.getUsername(),
        user.getEmail(),
        user.getDisplayName(),
        description,
        paths.avatar(user.getUserId()));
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
