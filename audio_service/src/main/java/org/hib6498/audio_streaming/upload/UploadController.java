package org.hib6498.audio_streaming.upload;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.net.URI;
import org.hib6498.audio_streaming.user.UserInfoEntity;
import org.hib6498.audio_streaming.user.UserService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/uploads")
public class UploadController {
  private final UploadService uploadService;
  private final UserService userService;

  public UploadController(UploadService uploadService, UserService userService) {
    this.uploadService = uploadService;
    this.userService = userService;
  }

  @PostMapping
  public ResponseEntity<CreateUploadResponse> start(
      @Valid @RequestBody CreateUploadRequest request,
      @AuthenticationPrincipal UserInfoEntity principal,
      HttpServletRequest http) {
    // Resolved before the service opens its transaction: this may call the auth service.
    UserInfoEntity owner = userService.populateUserInfoObject(principal);
    CreateUploadResponse response = uploadService.start(owner, request);
    URI location = URI.create(http.getContextPath() + "/uploads/" + response.uploadId());
    return ResponseEntity.created(location).body(response);
  }

  @GetMapping("/{uploadId}")
  public UploadStatusResponse get(
      @PathVariable Long uploadId, @AuthenticationPrincipal UserInfoEntity principal) {
    return uploadService.get(uploadId, principal.getUserId());
  }

  @PostMapping("/{uploadId}/complete")
  public ResponseEntity<CompleteUploadResponse> complete(
      @PathVariable Long uploadId, @AuthenticationPrincipal UserInfoEntity principal) {
    return ResponseEntity.accepted().body(uploadService.complete(uploadId, principal.getUserId()));
  }
}
