package org.hib6498.engagement.security;

import org.hib6498.common.security.ApiSecurityErrorHandler;
import org.hib6498.common.security.ManagementAccess;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
@EnableWebSecurity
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
        .exceptionHandling(
            handling ->
                handling
                    .authenticationEntryPoint(securityErrorHandler)
                    .accessDeniedHandler(securityErrorHandler))
        .authorizeHttpRequests(
            request ->
                request
                    .requestMatchers("/error")
                    .permitAll()
                    // counts are public, like the track lists they belong to
                    .requestMatchers(HttpMethod.GET, "/tracks/stats")
                    .permitAll()
                    .requestMatchers(ManagementAccess.open(environment))
                    .permitAll()
                    .requestMatchers(ManagementAccess.closed())
                    .denyAll()
                    // anonymous listening counts too; these are rate limited
                    .requestMatchers(HttpMethod.POST, "/plays")
                    .permitAll()
                    .anyRequest()
                    .authenticated())
        .addFilterAfter(jwtFilter, UsernamePasswordAuthenticationFilter.class)
        .build();
  }
}
