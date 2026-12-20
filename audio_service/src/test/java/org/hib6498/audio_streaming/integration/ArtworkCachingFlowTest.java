package org.hib6498.audio_streaming.integration;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.hib6498.audio_streaming.integration.ApiClient.Reply;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;

/**
 * HTTP caching of images and stream links, end to end (Phase 10): a tag from the storage key, a 304
 * for a client that already has the image, one cache rule for what everyone may see and another for
 * what only some may, and no caching at all for signed links.
 */
class ArtworkCachingFlowTest extends AbstractIntegrationTest {
  private static final long OWNER = 9301;

  private Reply getIfNoneMatch(String path, String token, String etag) {
    HttpHeaders headers = new HttpHeaders();
    headers.set(HttpHeaders.IF_NONE_MATCH, etag);
    return api.send(HttpMethod.GET, path, token, null, null, headers);
  }

  @Test
  void published_artwork_has_a_tag_is_cacheable_and_revalidates_with_304() {
    seedUser(OWNER, "cache_owner", "Cache Owner");
    long trackId = publishTrack(token(OWNER), "Cached cover");
    String path = "/tracks/" + trackId + "/artwork";

    Reply first = api.get(path, null);
    assertThat(first.status()).isEqualTo(200);
    String etag = first.headers().getETag();
    assertThat(etag).isNotBlank();
    assertThat(first.headers().getCacheControl()).contains("max-age=60").contains("public");

    Reply again = getIfNoneMatch(path, null, etag);
    assertThat(again.status()).isEqualTo(304);
    assertThat(again.body()).isEmpty();
    assertThat(again.headers().getETag()).isEqualTo(etag);
  }

  @Test
  void a_replaced_artwork_gets_a_new_tag_and_the_old_tag_no_longer_matches() {
    seedUser(OWNER, "cache_owner", "Cache Owner");
    String owner = token(OWNER);
    long trackId = publishTrack(owner, "Replaced cover");
    String path = "/tracks/" + trackId + "/artwork";
    String before = api.get(path, null).headers().getETag();

    byte[] cover = png();
    assertThat(api.putFile(path, owner, cover, "image/png").status()).isEqualTo(204);

    Reply changed = getIfNoneMatch(path, null, before);
    assertThat(changed.status()).isEqualTo(200);
    assertThat(changed.body()).isEqualTo(cover);
    String after = changed.headers().getETag();
    assertThat(after).isNotEqualTo(before);
    assertThat(getIfNoneMatch(path, null, after).status()).isEqualTo(304);
  }

  @Test
  void the_artwork_of_a_track_that_is_not_published_is_never_kept_without_asking_again() {
    seedUser(OWNER, "cache_owner", "Cache Owner");
    String owner = token(OWNER);
    long trackId = draftTrack(owner, "Draft cover");

    Reply reply = api.get("/tracks/" + trackId + "/artwork", owner);

    assertThat(reply.status()).isEqualTo(200);
    assertThat(reply.headers().getCacheControl()).contains("no-cache").contains("private");
    assertThat(reply.headers().getCacheControl()).doesNotContain("public");
  }

  @Test
  void the_artwork_of_a_track_the_caller_may_not_see_is_404_even_with_a_tag() {
    seedUser(OWNER, "cache_owner", "Cache Owner");
    seedUser(OWNER + 1, "cache_stranger", "Cache Stranger");
    long trackId = draftTrack(token(OWNER), "Hidden cover");
    String path = "/tracks/" + trackId + "/artwork";
    String ownTag = api.get(path, token(OWNER)).headers().getETag();

    // the tag of an image the caller may not see must not unlock a 304 (or confirm it exists)
    assertThat(getIfNoneMatch(path, token(OWNER + 1), ownTag).status()).isEqualTo(404);
  }

  @Test
  void a_signed_stream_link_is_never_cached() {
    seedUser(OWNER, "cache_owner", "Cache Owner");
    String owner = token(OWNER);
    long trackId = publishTrack(owner, "Streamed");

    Reply reply = api.get("/tracks/" + trackId + "/stream-url", owner);

    assertThat(reply.status()).as(reply.text()).isEqualTo(200);
    assertThat(reply.headers().getCacheControl()).isEqualTo("no-store");
  }

  @Test
  void playlist_artwork_has_a_tag_and_revalidates_with_304() {
    seedUser(OWNER, "cache_owner", "Cache Owner");
    String owner = token(OWNER);
    long playlistId =
        api.postJson("/playlists", owner, Map.of("title", "Cached list"))
            .json()
            .get("playlistId")
            .asLong();
    String path = "/playlists/" + playlistId + "/artwork";

    Reply first = api.get(path, null);
    assertThat(first.status()).isEqualTo(200);
    String etag = first.headers().getETag();
    assertThat(first.headers().getCacheControl()).contains("public");
    assertThat(getIfNoneMatch(path, null, etag).status()).isEqualTo(304);
    assertThat(getIfNoneMatch("/playlists/999999999/artwork", null, "*").status()).isEqualTo(404);
  }
}
