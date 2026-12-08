package org.hib6498.audio_streaming.upload;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.net.URI;
import org.hib6498.audio_streaming.security.AuthenticatedUser;
import org.hib6498.audio_streaming.user.UserRef;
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
      @AuthenticationPrincipal AuthenticatedUser principal,
      HttpServletRequest http) {
    // Resolved before the service opens its transaction: this may call the auth service.
    UserRef owner = userService.ensureKnown(principal == null ? null : principal.userId());
    CreateUploadResponse response = uploadService.start(owner.userId(), request);
    URI location = URI.create(http.getContextPath() + "/uploads/" + response.uploadId());
    return ResponseEntity.created(location).body(response);
  }

  @GetMapping("/{uploadId}")
  public UploadStatusResponse get(
      @PathVariable Long uploadId, @AuthenticationPrincipal AuthenticatedUser principal) {
    return uploadService.get(uploadId, principal.userId());
  }

  @PostMapping("/{uploadId}/complete")
  public ResponseEntity<CompleteUploadResponse> complete(
      @PathVariable Long uploadId, @AuthenticationPrincipal AuthenticatedUser principal) {
    return ResponseEntity.accepted().body(uploadService.complete(uploadId, principal.userId()));
  }
}
