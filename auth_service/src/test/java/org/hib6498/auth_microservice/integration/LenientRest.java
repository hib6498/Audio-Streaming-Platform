package org.hib6498.auth_microservice.integration;

import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/** Returns 4xx and 5xx answers instead of throwing, because the tests assert on them. */
final class LenientRest {
  private final RestClient client =
      RestClient.builder()
          .requestFactory(new JdkClientHttpRequestFactory())
          .defaultStatusHandler(status -> true, (request, response) -> {})
          .build();

  <T> ResponseEntity<T> exchange(
      String url, HttpMethod method, HttpEntity<?> entity, Class<T> type) {
    RestClient.RequestBodySpec request =
        client.method(method).uri(url).headers(h -> h.addAll(entity.getHeaders()));
    Object body = entity.getBody();
    if (body != null) request.body(body);
    return request.retrieve().toEntity(type);
  }
}
