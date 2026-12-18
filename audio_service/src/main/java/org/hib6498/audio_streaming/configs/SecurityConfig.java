package org.hib6498.audio_streaming.configs;

import org.hib6498.audio_streaming.security.ApiSecurityErrorHandler;
import org.hib6498.audio_streaming.security.JWTFilter;
import org.hib6498.audio_streaming.security.ManagementAccess;
import org.hib6498.audio_streaming.security.PublicEndpoints;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {
  private final JWTFilter jwtFilter;
  private final ApiSecurityErrorHandler securityErrorHandler;

  public SecurityConfig(JWTFilter jwtFilter, ApiSecurityErrorHandler securityErrorHandler) {
    this.jwtFilter = jwtFilter;
    this.securityErrorHandler = securityErrorHandler;
  }

  @Bean
  public SecurityFilterChain filterChain(HttpSecurity http, Environment environment)
      throws Exception {
    return http.csrf(AbstractHttpConfigurer::disable)
        .httpBasic(AbstractHttpConfigurer::disable)
        .cors(Customizer.withDefaults())
        .sessionManagement(
            session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .exceptionHandling(handling ->
            handling
                .authenticationEntryPoint(securityErrorHandler)
                .accessDeniedHandler(securityErrorHandler))
        .authorizeHttpRequests(request ->
            request
                .requestMatchers("/error")
                .permitAll()
                .requestMatchers(ManagementAccess.open(environment))
                .permitAll()
                .requestMatchers(ManagementAccess.closed())
                .denyAll()
                .requestMatchers(HttpMethod.GET, PublicEndpoints.getPatterns())
                .permitAll()
                .anyRequest()
                .authenticated())
        .addFilterAfter(jwtFilter, UsernamePasswordAuthenticationFilter.class)
        .build();
  }
}
