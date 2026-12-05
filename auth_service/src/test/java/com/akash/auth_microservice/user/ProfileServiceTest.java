package com.akash.auth_microservice.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.akash.auth_microservice.exceptions.ApiException;
import com.akash.auth_microservice.exceptions.ErrorCode;
import com.akash.auth_microservice.exceptions.ValidationFailedException;
import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;

@ExtendWith(MockitoExtension.class)
class ProfileServiceTest {

  private static final byte[] PNG = {
    (byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0, 1, 2, 3
  };
  private static final byte[] JPEG = {
    (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 0, 0, 0, 0, 0, 0, 0, 1
  };

  @TempDir Path dir;
  @Mock ProfileRepository profileRepository;
  @Mock UserService userService;

  AvatarStorage storage;
  ProfileService service;
  final User user = new User().setUserId(7L);

  @BeforeEach
  void setUp() {
    storage = new AvatarStorage(dir.toString());
    service = new ProfileService(profileRepository, userService, storage, 100);
  }

  private static MockMultipartFile file(String type, byte[] bytes) {
    return new MockMultipartFile("file", "me.img", type, bytes);
  }

  private static ApiException apiFailure(Runnable action) {
    try {
      action.run();
    } catch (ApiException e) {
      return e;
    }
    throw new AssertionError("expected an ApiException");
  }

  // ---------------------------------------------------------------- description

  @Test
  void the_description_is_trimmed_and_stored() {
    Profile profile = new Profile();
    when(profileRepository.findById(7L)).thenReturn(Optional.of(profile));

    String stored = service.updateDescription(user, "  Hello  ");

    assertThat(stored).isEqualTo("Hello");
    assertThat(profile.getDescription()).isEqualTo("Hello");
  }

  @Test
  void null_clears_the_description_and_a_blank_one_counts_as_none() {
    Profile profile = new Profile().setDescription("old");
    when(profileRepository.findById(7L)).thenReturn(Optional.of(profile));

    assertThat(service.updateDescription(user, null)).isNull();
    assertThat(service.updateDescription(user, "   ")).isNull();
    assertThat(profile.getDescription()).isNull();
  }

  @Test
  void a_description_of_501_characters_is_422_and_500_is_fine() {
    Profile profile = new Profile();
    when(profileRepository.findById(7L)).thenReturn(Optional.of(profile));

    assertThat(service.updateDescription(user, "d".repeat(500))).hasSize(500);
    assertThatThrownBy(() -> service.updateDescription(user, "d".repeat(501)))
        .isInstanceOfSatisfying(
            ValidationFailedException.class,
            e ->
                assertThat(e.getErrors())
                    .extracting(i -> i.field())
                    .containsExactly("description"));
  }

  @Test
  void a_user_without_a_profile_row_gets_one() {
    when(profileRepository.findById(7L)).thenReturn(Optional.empty());
    when(profileRepository.save(any(Profile.class))).thenAnswer(call -> call.getArgument(0));

    service.updateDescription(user, "Hi");

    verify(profileRepository).save(any(Profile.class));
  }

  // ---------------------------------------------------------------- avatar upload

  @Test
  void a_valid_avatar_is_stored_under_a_name_that_matches_its_real_type() {
    Profile profile = new Profile();
    when(profileRepository.findById(7L)).thenReturn(Optional.of(profile));

    service.replaceAvatar(user, file("image/png", PNG));

    assertThat(profile.getProfilePic()).endsWith(".png");
    assertThat(Files.exists(dir.resolve(profile.getProfilePic()))).isTrue();
    verify(profileRepository).save(profile);
  }

  @Test
  void replacing_an_avatar_deletes_the_previous_file() throws Exception {
    String previous = storage.save(new ByteArrayInputStream(new byte[] {9}), "jpg");
    Profile profile = new Profile().setProfilePic(previous);
    when(profileRepository.findById(7L)).thenReturn(Optional.of(profile));

    service.replaceAvatar(user, file("image/jpeg", JPEG));

    assertThat(profile.getProfilePic()).endsWith(".jpg").isNotEqualTo(previous);
    assertThat(Files.exists(dir.resolve(previous))).isFalse();
  }

  @Test
  void the_file_extension_comes_from_the_content_never_from_the_uploaded_name() {
    Profile profile = new Profile();
    when(profileRepository.findById(7L)).thenReturn(Optional.of(profile));

    service.replaceAvatar(user, new MockMultipartFile("file", "evil.php", "image/png", PNG));

    assertThat(profile.getProfilePic()).endsWith(".png").doesNotContain("php");
  }

  @Test
  void a_file_over_the_limit_is_413() {
    ApiException e =
        apiFailure(() -> service.replaceAvatar(user, file("image/png", new byte[101])));

    assertThat(e.getCode()).isEqualTo(ErrorCode.PAYLOAD_TOO_LARGE);
    verify(profileRepository, never()).save(any());
  }

  @Test
  void an_unsupported_declared_type_is_415() {
    assertThat(apiFailure(() -> service.replaceAvatar(user, file("image/gif", PNG))).getCode())
        .isEqualTo(ErrorCode.UNSUPPORTED_MEDIA_TYPE);
  }

  @Test
  void bytes_that_are_not_an_image_are_415_even_when_the_declared_type_is_fine() {
    byte[] text = "just some text, not an image".substring(0, 20).getBytes();

    assertThat(apiFailure(() -> service.replaceAvatar(user, file("image/png", text))).getCode())
        .isEqualTo(ErrorCode.UNSUPPORTED_MEDIA_TYPE);
  }

  @Test
  void a_jpeg_declared_as_png_is_415_because_one_of_them_is_lying() {
    assertThat(apiFailure(() -> service.replaceAvatar(user, file("image/png", JPEG))).getCode())
        .isEqualTo(ErrorCode.UNSUPPORTED_MEDIA_TYPE);
  }

  @Test
  void a_missing_or_empty_file_is_422_on_the_field_file() {
    assertThatThrownBy(() -> service.replaceAvatar(user, null))
        .isInstanceOfSatisfying(
            ValidationFailedException.class,
            e -> assertThat(e.getErrors()).extracting(i -> i.field()).containsExactly("file"));
    assertThatThrownBy(() -> service.replaceAvatar(user, file("image/png", new byte[0])))
        .isInstanceOf(ValidationFailedException.class);
  }

  // ---------------------------------------------------------------- avatar download

  @Test
  void a_user_without_an_avatar_gets_the_default_png() {
    when(profileRepository.findById(7L)).thenReturn(Optional.of(new Profile()));

    ProfileService.Avatar avatar = service.avatarOf(7L);

    assertThat(avatar.contentType()).isEqualTo(MediaType.IMAGE_PNG);
    assertThat(avatar.resource().exists()).isTrue();
  }

  @Test
  void a_stored_avatar_is_served_with_the_type_its_name_says() {
    String name = storage.save(new ByteArrayInputStream(JPEG), "jpg");
    when(profileRepository.findById(7L)).thenReturn(Optional.of(new Profile().setProfilePic(name)));

    assertThat(service.avatarOf(7L).contentType()).isEqualTo(MediaType.IMAGE_JPEG);
  }

  @Test
  void a_stored_avatar_whose_file_has_gone_falls_back_to_the_default() {
    when(profileRepository.findById(7L))
        .thenReturn(Optional.of(new Profile().setProfilePic("gone.png")));

    assertThat(service.avatarOf(7L).resource().exists()).isTrue();
    assertThat(service.avatarOf(7L).contentType()).isEqualTo(MediaType.IMAGE_PNG);
  }

  @Test
  void the_avatar_of_an_unknown_user_is_404_user_not_found() {
    when(userService.loadUserById(7L))
        .thenThrow(new ApiException(ErrorCode.USER_NOT_FOUND, "missing"));

    assertThat(apiFailure(() -> service.avatarOf(7L)).getCode())
        .isEqualTo(ErrorCode.USER_NOT_FOUND);
  }
}
