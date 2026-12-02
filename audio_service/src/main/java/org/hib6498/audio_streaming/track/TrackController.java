package org.hib6498.audio_streaming.track;

import java.net.URL;
import java.util.List;
import java.util.Objects;
import org.hib6498.audio_streaming.store.S3StorageService;
import org.hib6498.audio_streaming.store.StorageService;
import org.hib6498.audio_streaming.track.dtos.*;
import org.hib6498.audio_streaming.user.UserInfoEntity;
import org.hib6498.audio_streaming.user.UserService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/track")
public class TrackController {
  @Autowired private TrackService trackService;
  @Autowired private StorageService storageService;
  @Autowired private UserService userService;
  @Autowired private TrackUserService trackUserService;
  @Autowired private S3StorageService s3StorageService;

  @GetMapping("/{trackId}")
  public ResponseEntity<TrackInfo> getTrack(@PathVariable Long trackId) {
    TrackEntity details = trackService.getTrack(trackId);

    TrackInfo response = TrackInfo.from(details);
    return ResponseEntity.ok(response);
  }

  @GetMapping("{trackId}/stream-url")
  public ResponseEntity<String> getTrackStreamUrl(@PathVariable Long trackId) {
    TrackEntity track = trackService.getTrackWithStore(trackId);
    URL s3Url = s3StorageService.generatePresignedGetUrlForTrack(track);
    return ResponseEntity.ok(s3Url.toString());
  }

  @GetMapping("/{trackId}/artwork")
  public ResponseEntity<Resource> getTrackArtwork(@PathVariable Long trackId) {
    TrackEntity details = trackService.getTrack(trackId);

    if (Objects.isNull(details.getCoverArt())) {
      Resource defaultArt = new ClassPathResource("static/music-note-nobg.png");
      return ResponseEntity.ok().contentType(MediaType.IMAGE_PNG).body(defaultArt);
    }

    Resource trackResource = storageService.loadAsResource(details.getCoverArt());
    return ResponseEntity.ok().contentType(MediaType.IMAGE_JPEG).body(trackResource);
  }

  @GetMapping("/all")
  public ResponseEntity<List<TracksForArtist>> getAllTracks() {
    return ResponseEntity.ok(trackUserService.getAllTracks());
  }

  @PutMapping(path = "/{trackId}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  public ResponseEntity<TrackInfo> updateTrackMetadata(
      @PathVariable Long trackId,
      @ModelAttribute UpdateTrackMetadataRequest detailsDTO,
      @AuthenticationPrincipal UserInfoEntity userInfo) {
    UserInfoEntity user = userService.populateUserInfoObject(userInfo);

    TrackEntity trackEntity = trackService.saveTrackMetadata(user, detailsDTO, trackId);
    return ResponseEntity.ok(TrackInfo.from(trackEntity));
  }

  @DeleteMapping(value = "/{trackId}")
  public ResponseEntity<Void> deleteTrack(
      @PathVariable Long trackId, @AuthenticationPrincipal UserInfoEntity userInfo) {
    UserInfoEntity user = userService.populateUserInfoObject(userInfo);
    trackService.deleteTrack(trackId, user);

    return ResponseEntity.ok().build();
  }
}
