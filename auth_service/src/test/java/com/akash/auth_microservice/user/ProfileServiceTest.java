package com.akash.auth_microservice.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.akash.auth_microservice.exceptions.ApiException;
import com.akash.auth_microservice.exceptions.ErrorCode;
import com.akash.auth_microservice.exceptions.StorageException;
import com.akash.auth_microservice.exceptions.ValidationFailedException;
import com.akash.auth_microservice.store.InMemoryObjectStorage;
import com.akash.auth_microservice.store.StorageKey;
import java.io.ByteArrayInputStream;
import com.akash.auth_microservice.utils.ImageCaching;
import java.util.List;
import com.akash.auth_microservice.store.StoredObject;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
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

  @Mock ProfileRepository profileRepository;
  @Mock UserService userService;
  @Mock UserRepository userRepository;

  InMemoryObjectStorage storage;
  ProfileService service;
  final Long user = 7L;

  @BeforeEach
  void setUp() {
    storage = new InMemoryObjectStorage();
    service = new ProfileService(profileRepository, userRepository, userService, storage, 100);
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
    when(userRepository.getReferenceById(7L)).thenReturn(new User().setUserId(7L));
    when(profileRepository.save(any(Profile.class))).thenAnswer(call -> call.getArgument(0));

    service.updateDescription(user, "Hi");

    verify(profileRepository).save(any(Profile.class));
  }

  // ---------------------------------------------------------------- avatar upload

  @Test
  void a_valid_avatar_is_stored_under_a_key_that_matches_its_real_type() {
    Profile profile = new Profile();
    when(profileRepository.findById(7L)).thenReturn(Optional.of(profile));

    service.replaceAvatar(user, file("image/png", PNG));

    assertThat(profile.getProfilePic()).matches("avatars/users/7/[0-9a-f-]{36}\\.png");
    StorageKey key = new StorageKey(profile.getProfilePic());
    assertThat(storage.contains(key)).isTrue();
    assertThat(storage.contentTypeOf(key)).isEqualTo("image/png");
    verify(profileRepository).save(profile);
  }

  @Test
  void replacing_an_avatar_deletes_the_previous_object() {
    StorageKey previous = new StorageKey("avatars/users/7/old.jpg");
    storage.put(previous, new ByteArrayInputStream(new byte[] {9}), 1, "image/jpeg");
    Profile profile = new Profile().setProfilePic(previous.path());
    when(profileRepository.findById(7L)).thenReturn(Optional.of(profile));

    service.replaceAvatar(user, file("image/jpeg", JPEG));

    assertThat(profile.getProfilePic()).endsWith(".jpg").isNotEqualTo(previous.path());
    assertThat(storage.contains(previous)).isFalse();
    assertThat(storage.contains(new StorageKey(profile.getProfilePic()))).isTrue();
  }

  @Test
  void a_failure_deleting_the_previous_object_does_not_fail_the_replacement() {
    Profile profile = new Profile().setProfilePic("avatars/users/7/old.jpg");
    when(profileRepository.findById(7L)).thenReturn(Optional.of(profile));
    // the new avatar is stored while the store still works, then it breaks for the cleanup
    InMemoryObjectStorage flaky =
        new InMemoryObjectStorage() {
          @Override
          public void delete(StorageKey key) {
            throw new StorageException("store down", null);
          }
        };
    ProfileService withFlakyStore = new ProfileService(profileRepository, userRepository, userService, flaky, 100);

    withFlakyStore.replaceAvatar(user, file("image/png", PNG));

    assertThat(profile.getProfilePic()).startsWith("avatars/users/7/").endsWith(".png");
  }

  @Test
  void when_storing_fails_the_profile_keeps_its_current_avatar() {
    Profile profile = new Profile().setProfilePic("avatars/users/7/old.jpg");
    when(profileRepository.findById(7L)).thenReturn(Optional.of(profile));
    storage.failAllCalls(new StorageException("store down", null));

    assertThatThrownBy(() -> service.replaceAvatar(user, file("image/png", PNG)))
        .isInstanceOf(StorageException.class);

    assertThat(profile.getProfilePic()).isEqualTo("avatars/users/7/old.jpg");
    verify(profileRepository, never()).save(any());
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
  void a_stored_avatar_is_served_with_the_type_its_key_says() throws Exception {
    StorageKey key = new StorageKey("avatars/users/7/a.jpg");
    storage.put(key, new ByteArrayInputStream(JPEG), JPEG.length, "image/jpeg");
    when(profileRepository.findById(7L))
        .thenReturn(Optional.of(new Profile().setProfilePic(key.path())));

    ProfileService.Avatar avatar = service.avatarOf(7L);

    assertThat(avatar.contentType()).isEqualTo(MediaType.IMAGE_JPEG);
    assertThat(avatar.resource().getInputStream().readAllBytes()).isEqualTo(JPEG);
  }

  @Test
  void a_stored_avatar_whose_object_has_gone_falls_back_to_the_default() {
    when(profileRepository.findById(7L))
        .thenReturn(Optional.of(new Profile().setProfilePic("avatars/users/7/gone.png")));

    assertThat(service.avatarOf(7L).resource().exists()).isTrue();
    assertThat(service.avatarOf(7L).contentType()).isEqualTo(MediaType.IMAGE_PNG);
  }

  @Test
  void a_stored_value_that_is_not_a_valid_key_falls_back_to_the_default() {
    when(profileRepository.findById(7L))
        .thenReturn(Optional.of(new Profile().setProfilePic("../etc/passwd")));

    assertThat(service.avatarOf(7L).contentType()).isEqualTo(MediaType.IMAGE_PNG);
  }

  @Test
  void the_avatar_of_an_unknown_user_is_404_user_not_found() {
    when(userService.loadUserById(7L))
        .thenThrow(new ApiException(ErrorCode.USER_NOT_FOUND, "missing"));

    assertThat(apiFailure(() -> service.avatarOf(7L)).getCode())
        .isEqualTo(ErrorCode.USER_NOT_FOUND);
  }

  @Test
  void the_avatar_tag_comes_from_the_stored_path_and_the_image_is_read_only_when_asked_for() {
    AtomicInteger reads = new AtomicInteger();
    InMemoryObjectStorage counting =
        new InMemoryObjectStorage() {
          @Override
          public Optional<StoredObject> get(StorageKey key) {
            reads.incrementAndGet();
            return super.get(key);
          }
        };
    ProfileService counted =
        new ProfileService(profileRepository, userRepository, userService, counting, 100);
    when(profileRepository.findById(7L))
        .thenReturn(Optional.of(new Profile().setProfilePic("avatars/users/7/a.png")));

    ProfileService.Avatar avatar = counted.avatarOf(7L);

    assertThat(avatar.etag()).isEqualTo(ImageCaching.etagOf("avatars/users/7/a.png"));
    assertThat(reads).as("a request that has this tag never reads storage").hasValue(0);

    avatar.served();
    avatar.served(); // asked twice, read once
    assertThat(reads).hasValue(1);
  }

  @Test
  void a_new_avatar_has_a_new_tag_and_the_default_has_one_of_its_own() {
    when(profileRepository.findById(7L))
        .thenReturn(Optional.of(new Profile().setProfilePic("avatars/users/7/a.png")))
        .thenReturn(Optional.of(new Profile().setProfilePic("avatars/users/7/b.png")))
        .thenReturn(Optional.of(new Profile()));

    String first = service.avatarOf(7L).etag();
    String second = service.avatarOf(7L).etag();
    String builtIn = service.avatarOf(7L).etag();

    assertThat(List.of(first, second, builtIn)).doesNotHaveDuplicates();
  }
}
