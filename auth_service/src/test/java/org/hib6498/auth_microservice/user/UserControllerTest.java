package org.hib6498.auth_microservice.user;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.hib6498.auth_microservice.config.JacksonConfig;
import org.hib6498.auth_microservice.exceptions.ApiException;
import org.hib6498.auth_microservice.exceptions.ApiExceptionHandler;
import org.hib6498.auth_microservice.exceptions.ApiExceptionHandler.FieldIssue;
import org.hib6498.auth_microservice.exceptions.ErrorCode;
import org.hib6498.auth_microservice.exceptions.ValidationFailedException;
import org.hib6498.auth_microservice.user.UserController.PatchProfileRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.converter.ResourceHttpMessageConverter;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** The HTTP side of /users. The services are mocked; who may call what is SecurityRulesTest. */
class UserControllerTest {

  private final UserService userService = mock(UserService.class);
  private final ProfileService profileService = mock(ProfileService.class);
  private final AuthenticatedUser caller = new AuthenticatedUser(7L);

  private MockMvc mvc;

  @BeforeEach
  void setUp() {
    Jackson2ObjectMapperBuilder builder = Jackson2ObjectMapperBuilder.json();
    new JacksonConfig().apiJsonCustomizer().customize(builder);
    ObjectMapper mapper = builder.build();
    mvc =
        MockMvcBuilders.standaloneSetup(
                new UserController(userService, profileService, new UserPaths("/api/v1")))
            .setControllerAdvice(new ApiExceptionHandler())
            .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
            .setMessageConverters(
                new ResourceHttpMessageConverter(), new MappingJackson2HttpMessageConverter(mapper))
            .build();
    when(userService.loadUserById(7L))
        .thenReturn(new UserAccount(7L, "ada77", "ada@example.com", "Ada"));
    SecurityContextHolder.getContext()
        .setAuthentication(new UsernamePasswordAuthenticationToken(caller, "", List.of()));
  }

  @AfterEach
  void tearDown() {
    SecurityContextHolder.clearContext();
  }

  // ---------------------------------------------------------------- GET /users/me

  @Test
  void me_is_the_full_private_view() throws Exception {
    when(profileService.descriptionOf(7L)).thenReturn("Hello");

    mvc.perform(get("/users/me"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.userId").value(7))
        .andExpect(jsonPath("$.username").value("ada77"))
        .andExpect(jsonPath("$.email").value("ada@example.com"))
        .andExpect(jsonPath("$.displayName").value("Ada"))
        .andExpect(jsonPath("$.description").value("Hello"))
        .andExpect(jsonPath("$.avatarUrl").value("/api/v1/users/7/avatar"))
        .andExpect(jsonPath("$.password").doesNotExist());
  }

  // ---------------------------------------------------------------- PATCH /users/me

  @Test
  void patching_the_description_returns_the_updated_me() throws Exception {
    when(profileService.updateDescription(7L, "New")).thenReturn("New");

    mvc.perform(
            patch("/users/me")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"description\":\"New\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.description").value("New"))
        .andExpect(jsonPath("$.username").value("ada77"));
  }

  @Test
  void a_description_that_is_null_is_passed_on_as_clear() throws Exception {
    when(profileService.updateDescription(7L, null)).thenReturn(null);

    mvc.perform(
            patch("/users/me")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"description\":null}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.description").doesNotExist());

    ArgumentCaptor<String> sent = ArgumentCaptor.forClass(String.class);
    verify(profileService).updateDescription(eq(7L), sent.capture());
    org.assertj.core.api.Assertions.assertThat(sent.getValue()).isNull();
  }

  @Test
  void an_empty_patch_is_422_on_the_field_body_and_changes_nothing() throws Exception {
    mvc.perform(patch("/users/me").contentType(MediaType.APPLICATION_JSON).content("{}"))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
        .andExpect(jsonPath("$.errors[0].field").value("body"));

    verifyNoInteractions(profileService);
  }

  @Test
  void a_too_long_description_is_422() throws Exception {
    when(profileService.updateDescription(any(), any()))
        .thenThrow(
            new ValidationFailedException(List.of(new FieldIssue("description", "too long"))));

    mvc.perform(
            patch("/users/me")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"description\":\"x\"}"))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.errors[0].field").value("description"));
  }

  @Test
  void the_patch_request_tells_absent_from_null() {
    PatchProfileRequest absent = new PatchProfileRequest();
    PatchProfileRequest cleared = new PatchProfileRequest();
    cleared.setDescription(null);

    org.assertj.core.api.Assertions.assertThat(absent.hasDescription()).isFalse();
    org.assertj.core.api.Assertions.assertThat(cleared.hasDescription()).isTrue();
  }

  // ---------------------------------------------------------------- PUT /users/me/avatar

  private static MockMultipartFile image() {
    return new MockMultipartFile("file", "me.png", "image/png", new byte[] {1, 2, 3});
  }

  @Test
  void uploading_an_avatar_is_204_with_no_body() throws Exception {
    mvc.perform(multipart(HttpMethod.PUT, "/users/me/avatar").file(image()))
        .andExpect(status().isNoContent())
        .andExpect(content().string(""));

    verify(profileService).replaceAvatar(eq(7L), any());
  }

  @Test
  void an_avatar_that_is_too_large_is_413_and_an_unsupported_one_is_415() throws Exception {
    doThrow(new ApiException(ErrorCode.PAYLOAD_TOO_LARGE, "big"))
        .doThrow(new ApiException(ErrorCode.UNSUPPORTED_MEDIA_TYPE, "type"))
        .when(profileService)
        .replaceAvatar(any(), any());

    mvc.perform(multipart(HttpMethod.PUT, "/users/me/avatar").file(image()))
        .andExpect(status().isPayloadTooLarge())
        .andExpect(jsonPath("$.code").value("PAYLOAD_TOO_LARGE"));
    mvc.perform(multipart(HttpMethod.PUT, "/users/me/avatar").file(image()))
        .andExpect(status().isUnsupportedMediaType())
        .andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"));
  }

  @Test
  void a_request_without_the_file_part_reaches_the_service_as_null_which_answers_422()
      throws Exception {
    doThrow(new ValidationFailedException(List.of(new FieldIssue("file", "is required"))))
        .when(profileService)
        .replaceAvatar(eq(7L), org.mockito.ArgumentMatchers.isNull());

    mvc.perform(
            multipart(HttpMethod.PUT, "/users/me/avatar")
                .file(new MockMultipartFile("other", new byte[] {1})))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.errors[0].field").value("file"));
  }

  // ---------------------------------------------------------------- public pages

  @Test
  void a_public_user_has_no_username_or_email() throws Exception {
    when(userService.loadUserById(9L)).thenReturn(new UserAccount(9L, "bo99", "bo@x.com", "Bo"));
    when(profileService.descriptionOf(9L)).thenReturn(null);

    mvc.perform(get("/users/9"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.userId").value(9))
        .andExpect(jsonPath("$.displayName").value("Bo"))
        .andExpect(jsonPath("$.avatarUrl").value("/api/v1/users/9/avatar"))
        .andExpect(jsonPath("$.username").doesNotExist())
        .andExpect(jsonPath("$.email").doesNotExist());
  }

  @Test
  void an_unknown_user_is_404_user_not_found() throws Exception {
    when(userService.loadUserById(9L))
        .thenThrow(new ApiException(ErrorCode.USER_NOT_FOUND, "missing"));

    mvc.perform(get("/users/9"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("USER_NOT_FOUND"));
  }

  @Test
  void the_avatar_is_the_image_with_its_content_type() throws Exception {
    when(profileService.avatarOf(9L))
        .thenReturn(
            ProfileService.Avatar.fixed(
                "\"v1\"", new ByteArrayResource(new byte[] {1, 2, 3}), MediaType.IMAGE_PNG));

    mvc.perform(get("/users/9/avatar"))
        .andExpect(status().isOk())
        .andExpect(content().contentType(MediaType.IMAGE_PNG))
        .andExpect(content().bytes(new byte[] {1, 2, 3}));
  }

  @Test
  void the_avatar_of_an_unknown_user_is_404() throws Exception {
    when(profileService.avatarOf(9L))
        .thenThrow(new ApiException(ErrorCode.USER_NOT_FOUND, "missing"));

    mvc.perform(get("/users/9/avatar"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("USER_NOT_FOUND"));
  }

  @Test
  void the_avatar_has_a_tag_and_may_be_cached_by_everyone() throws Exception {
    when(profileService.avatarOf(9L))
        .thenReturn(
            ProfileService.Avatar.fixed(
                "\"v1\"", new ByteArrayResource(new byte[] {1}), MediaType.IMAGE_PNG));

    mvc.perform(get("/users/9/avatar"))
        .andExpect(status().isOk())
        .andExpect(
            org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                .string("ETag", "\"v1\""))
        .andExpect(
            org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                .string("Cache-Control", org.hamcrest.Matchers.containsString("max-age=60")))
        .andExpect(
            org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                .string("Cache-Control", org.hamcrest.Matchers.containsString("public")));
  }

  @Test
  void a_request_that_already_has_the_current_avatar_gets_304_and_the_image_is_not_read()
      throws Exception {
    when(profileService.avatarOf(9L))
        .thenReturn(
            new ProfileService.Avatar(
                "\"v1\"",
                () -> {
                  throw new AssertionError("the image must not be read for a 304");
                }));

    mvc.perform(get("/users/9/avatar").header("If-None-Match", "\"v1\""))
        .andExpect(status().isNotModified())
        .andExpect(
            org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                .string("ETag", "\"v1\""))
        .andExpect(content().bytes(new byte[0]));
  }

  @Test
  void the_avatar_of_an_unknown_user_is_404_even_if_the_request_sends_a_tag() throws Exception {
    when(profileService.avatarOf(9L))
        .thenThrow(new ApiException(ErrorCode.USER_NOT_FOUND, "missing"));

    mvc.perform(get("/users/9/avatar").header("If-None-Match", "*"))
        .andExpect(status().isNotFound());
  }
}
