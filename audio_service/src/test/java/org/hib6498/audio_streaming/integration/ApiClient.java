package org.hib6498.audio_streaming.integration;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.function.Supplier;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

/**
 * A small HTTP client for the API under test. Never throws on 4xx/5xx: the tests assert on them.
 */
public final class ApiClient {
  private static final ObjectMapper JSON = new ObjectMapper();

  /** One HTTP answer. */
  public record Reply(int status, HttpHeaders headers, byte[] body) {
    public JsonNode json() {
      try {
        return JSON.readTree(body);
      } catch (IOException e) {
        throw new UncheckedIOException("Body is not JSON: " + text(), e);
      }
    }

    public String text() {
      return new String(body, StandardCharsets.UTF_8);
    }

    public String contentType() {
      return headers.getFirst(HttpHeaders.CONTENT_TYPE);
    }
  }

  private final TestRestTemplate rest =
      new TestRestTemplate(
          new RestTemplateBuilder()
              .requestFactory(
                  (Supplier<ClientHttpRequestFactory>) JdkClientHttpRequestFactory::new));
  private final String base;

  public ApiClient(String base) {
    this.base = base;
  }

  public Reply get(String path, String token) {
    return send(HttpMethod.GET, path, token, null, null);
  }

  public Reply delete(String path, String token) {
    return send(HttpMethod.DELETE, path, token, null, null);
  }

  public Reply putEmpty(String path, String token) {
    return send(HttpMethod.PUT, path, token, null, null);
  }

  public Reply postJson(String path, String token, Object body) {
    return send(HttpMethod.POST, path, token, toJson(body), MediaType.APPLICATION_JSON);
  }

  public Reply postEmpty(String path, String token) {
    return send(HttpMethod.POST, path, token, null, null);
  }

  public Reply patchJson(String path, String token, Object body) {
    return send(HttpMethod.PATCH, path, token, toJson(body), MediaType.APPLICATION_JSON);
  }

  /** PUT of a multipart form with one file part named {@code file}. */
  public Reply putFile(String path, String token, byte[] bytes, String contentType) {
    ByteArrayResource resource =
        new ByteArrayResource(bytes) {
          @Override
          public String getFilename() {
            return "upload.bin";
          }
        };
    HttpHeaders partHeaders = new HttpHeaders();
    partHeaders.setContentType(MediaType.parseMediaType(contentType));
    MultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
    form.add("file", new HttpEntity<>(resource, partHeaders));
    return send(HttpMethod.PUT, path, token, form, MediaType.MULTIPART_FORM_DATA);
  }

  public Reply send(HttpMethod method, String path, String token, Object body, MediaType type) {
    return send(method, path, token, body, type, new HttpHeaders());
  }

  public Reply send(
      HttpMethod method,
      String path,
      String token,
      Object body,
      MediaType type,
      HttpHeaders extra) {
    HttpHeaders headers = new HttpHeaders();
    headers.putAll(extra);
    if (token != null) headers.setBearerAuth(token);
    if (type != null) headers.setContentType(type);
    ResponseEntity<byte[]> response =
        rest.exchange(base + path, method, new HttpEntity<>(body, headers), byte[].class);
    byte[] payload = response.getBody() == null ? new byte[0] : response.getBody();
    return new Reply(response.getStatusCode().value(), response.getHeaders(), payload);
  }

  private static String toJson(Object body) {
    if (body instanceof String s) return s;
    try {
      return JSON.writeValueAsString(body);
    } catch (JsonProcessingException e) {
      throw new IllegalArgumentException(e);
    }
  }
}
