package org.hib6498.auth_microservice.utils;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

/** The caching rules for stored images; identical in both services (a copy guard enforces that). */
class ImageCachingTest {

  private static HttpHeaders ifNoneMatch(String value) {
    HttpHeaders headers = new HttpHeaders();
    headers.set(HttpHeaders.IF_NONE_MATCH, value);
    return headers;
  }

  @Test
  void the_etag_is_quoted_stable_and_different_per_file() {
    String one = ImageCaching.etagOf("tracks/5/9f1c.png");

    assertThat(one).startsWith("\"").endsWith("\"").hasSize(34);
    assertThat(ImageCaching.etagOf("tracks/5/9f1c.png")).isEqualTo(one);
    assertThat(ImageCaching.etagOf("tracks/5/77aa.png")).isNotEqualTo(one);
  }

  @Test
  void the_etag_does_not_reveal_the_storage_key() {
    assertThat(ImageCaching.etagOf("tracks/5/9f1c.png")).doesNotContain("tracks", "9f1c", "png");
  }

  @Test
  void a_matching_tag_is_not_modified_whether_strong_weak_listed_or_a_star() {
    String etag = ImageCaching.etagOf("k");

    assertThat(ImageCaching.notModified(ifNoneMatch(etag), etag)).isTrue();
    assertThat(ImageCaching.notModified(ifNoneMatch("W/" + etag), etag)).isTrue();
    assertThat(ImageCaching.notModified(ifNoneMatch("\"other\", " + etag), etag)).isTrue();
    assertThat(ImageCaching.notModified(ifNoneMatch("*"), etag)).isTrue();
  }

  @Test
  void another_tag_or_no_header_means_send_the_image() {
    String etag = ImageCaching.etagOf("k");

    assertThat(ImageCaching.notModified(ifNoneMatch(ImageCaching.etagOf("older")), etag)).isFalse();
    assertThat(ImageCaching.notModified(new HttpHeaders(), etag)).isFalse();
  }

  @Test
  void an_image_anyone_may_see_is_cached_by_everyone_for_a_minute() {
    String etag = ImageCaching.etagOf("k");
    Resource bytes = new ByteArrayResource(new byte[] {1, 2, 3});

    ResponseEntity<Resource> response =
        ImageCaching.ok(etag, true, new ImageCaching.Served(bytes, MediaType.IMAGE_PNG));

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(response.getHeaders().getETag()).isEqualTo(etag);
    assertThat(response.getHeaders().getCacheControl()).contains("max-age=60").contains("public");
    assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.IMAGE_PNG);
    assertThat(response.getBody()).isSameAs(bytes);
  }

  @Test
  void an_image_only_some_may_see_is_kept_by_nobody_without_asking_again() {
    ResponseEntity<Resource> response =
        ImageCaching.ok(
            ImageCaching.etagOf("k"),
            false,
            new ImageCaching.Served(new ByteArrayResource(new byte[] {1}), MediaType.IMAGE_PNG));

    assertThat(response.getHeaders().getCacheControl()).contains("no-cache").contains("private");
    assertThat(response.getHeaders().getCacheControl()).doesNotContain("public", "max-age");
  }

  @Test
  void a_not_modified_answer_has_the_tag_and_the_cache_rules_and_no_body() {
    String etag = ImageCaching.etagOf("k");

    ResponseEntity<Resource> response = ImageCaching.notModifiedResponse(etag, true);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_MODIFIED);
    assertThat(response.getHeaders().getETag()).isEqualTo(etag);
    assertThat(response.getHeaders().getCacheControl()).contains("max-age=60");
    assertThat(response.getBody()).isNull();
  }

  @Test
  void a_value_that_is_asked_for_twice_is_worked_out_once() {
    AtomicInteger calls = new AtomicInteger();
    var once = ImageCaching.once(() -> "value " + calls.incrementAndGet());

    assertThat(once.get()).isEqualTo("value 1");
    assertThat(once.get()).isEqualTo("value 1");
    assertThat(calls).hasValue(1);
  }

  @Test
  void a_value_that_was_never_asked_for_is_never_worked_out() {
    AtomicInteger calls = new AtomicInteger();

    ImageCaching.once(calls::incrementAndGet);

    assertThat(calls).hasValue(0);
  }
}
