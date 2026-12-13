package org.hib6498.audio_streaming.configs;

import java.net.http.HttpClient;
import org.hib6498.audio_streaming.user.AuthClientProperties;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * The two clients for auth_service: one signs in as this service, the other makes the calls. Both
 * have timeouts (see {@link AuthClientProperties}). The bearer token is added by the caller, not
 * here, so a rejected token can be replaced and the call repeated.
 */
@Configuration
public class AuthClientConfig {

  @Bean
  public RestClient authRestClient(
      RestClient.Builder builder,
      @Value("${AUTH_SERVICE_BASE_URL}") String baseUrl,
      AuthClientProperties properties) {
    return builder.baseUrl(baseUrl).requestFactory(requestFactory(properties)).build();
  }

  @Bean
  public RestClient loginRestClient(
      RestClient.Builder builder,
      @Value("${AUTH_SERVICE_BASE_URL}") String baseUrl,
      AuthClientProperties properties) {
    return builder.baseUrl(baseUrl).requestFactory(requestFactory(properties)).build();
  }

  /** HTTP/1.1 on purpose: the JDK client would otherwise try an h2c upgrade on plain HTTP. */
  private static ClientHttpRequestFactory requestFactory(AuthClientProperties properties) {
    HttpClient httpClient =
        HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(properties.connectTimeout())
            .build();
    JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
    factory.setReadTimeout(properties.readTimeout());
    return factory;
  }
}
