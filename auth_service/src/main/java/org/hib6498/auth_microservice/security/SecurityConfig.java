package org.hib6498.auth_microservice.security;

import java.util.List;
import org.hib6498.auth_microservice.audio_client.ServiceDetailsService;
import org.hib6498.auth_microservice.user.UserService;
import org.hib6498.common.security.ApiSecurityErrorHandler;
import org.hib6498.common.security.ManagementAccess;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

/**
 * Two chains. {@code /internal} is for other services and needs a service token. Everything else is
 * for people and is denied unless it is on the public list.
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {
  private final UserService uds;
  private final ServiceDetailsService sds;
  private final UserJWTFilter userJWTFilter;
  private final ServiceJWTFilter serviceJWTFilter;
  private final ApiSecurityErrorHandler errorHandler;

  public SecurityConfig(
      UserService uds,
      ServiceDetailsService sds,
      UserJWTFilter userJWTFilter,
      ServiceJWTFilter serviceJWTFilter,
      ApiSecurityErrorHandler errorHandler) {
    this.uds = uds;
    this.sds = sds;
    this.userJWTFilter = userJWTFilter;
    this.serviceJWTFilter = serviceJWTFilter;
    this.errorHandler = errorHandler;
  }

  @Bean
  public PasswordEncoder passwordEncoder() {
    return new BCryptPasswordEncoder();
  }

  @Bean("userAuthManager")
  @Primary
  public AuthenticationManager userAuthManager() {
    return new ProviderManager(List.of(userAuthProvider()));
  }

  @Bean("serviceAuthManager")
  public AuthenticationManager serviceAuthManager() {
    return new ProviderManager(List.of(serviceAuthProvider()));
  }

  @Bean("userAuthProvider")
  @Primary
  public AuthenticationProvider userAuthProvider() {
    DaoAuthenticationProvider provider = new DaoAuthenticationProvider(uds);
    provider.setPasswordEncoder(passwordEncoder());
    return provider;
  }

  @Bean("serviceAuthProvider")
  public AuthenticationProvider serviceAuthProvider() {
    DaoAuthenticationProvider provider = new DaoAuthenticationProvider(sds);
    provider.setPasswordEncoder(passwordEncoder());
    return provider;
  }

  @Bean
  @Order(1)
  public SecurityFilterChain internalFilterChain(HttpSecurity http) throws Exception {
    return http.securityMatcher("/internal/**")
        .csrf(AbstractHttpConfigurer::disable)
        .httpBasic(AbstractHttpConfigurer::disable)
        .cors(Customizer.withDefaults())
        .sessionManagement(
            session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .exceptionHandling(handling ->
            handling.authenticationEntryPoint(errorHandler).accessDeniedHandler(errorHandler))
        .authorizeHttpRequests(auth ->
            auth.requestMatchers(HttpMethod.POST, "/internal/service/login")
                .permitAll()
                .anyRequest()
                .authenticated())
        .addFilterBefore(serviceJWTFilter, UsernamePasswordAuthenticationFilter.class)
        .build();
  }

  @Bean
  @Order(2)
  public SecurityFilterChain userFilterChain(HttpSecurity http, Environment environment)
      throws Exception {
    return http.csrf(AbstractHttpConfigurer::disable)
        .httpBasic(AbstractHttpConfigurer::disable)
        .cors(Customizer.withDefaults())
        .sessionManagement(
            session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .exceptionHandling(handling ->
            handling.authenticationEntryPoint(errorHandler).accessDeniedHandler(errorHandler))
        .authorizeHttpRequests(auth ->
            auth.requestMatchers("/error")
                .permitAll()
                // operational endpoints: open on a management port of their own, only the
                // health status on this one
                .requestMatchers(ManagementAccess.open(environment))
                .permitAll()
                .requestMatchers(ManagementAccess.closed())
                .denyAll()
                // /users/me would also match the public /users/*, so it comes first
                .requestMatchers("/users/me", "/users/me/**")
                .authenticated()
                .requestMatchers(HttpMethod.POST, PublicEndpoints.postPatterns())
                .permitAll()
                .requestMatchers(HttpMethod.GET, PublicEndpoints.getPatterns())
                .permitAll()
                .anyRequest()
                .authenticated())
        .addFilterBefore(userJWTFilter, UsernamePasswordAuthenticationFilter.class)
        .build();
  }
}
