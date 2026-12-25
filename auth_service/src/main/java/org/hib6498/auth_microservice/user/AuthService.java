package org.hib6498.auth_microservice.user;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import org.hib6498.auth_microservice.exceptions.ApiException;
import org.hib6498.auth_microservice.exceptions.ApiExceptionHandler.FieldIssue;
import org.hib6498.auth_microservice.exceptions.ErrorCode;
import org.hib6498.auth_microservice.exceptions.ValidationFailedException;
import org.hib6498.auth_microservice.outbox.OutboxWriter;
import org.hib6498.auth_microservice.rabbitmq.RabbitMQConfig;
import org.hib6498.auth_microservice.refreshToken.RefreshTokenService;
import org.hib6498.auth_microservice.refreshToken.RefreshTokenService.IssuedRefreshToken;
import org.hib6498.auth_microservice.refreshToken.RefreshTokenService.Rotation;
import org.hib6498.auth_microservice.utils.AuthMetrics;
import org.hib6498.auth_microservice.utils.JWTUtils;
import org.hib6498.auth_microservice.utils.JWTUtils.AccessToken;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
public class AuthService {
  static final Pattern USERNAME = Pattern.compile("[A-Za-z0-9_.-]{3,30}");
  static final Pattern EMAIL = Pattern.compile("[^@\\s]+@[^@\\s]+\\.[^@\\s]+");
  static final int MAX_EMAIL_LENGTH = 255;
  static final int MIN_PASSWORD_LENGTH = 8;
  static final int MAX_PASSWORD_LENGTH = 128;
  static final int MAX_DISPLAY_NAME_LENGTH = 50;

  /** An access token, and the refresh token that goes with it (as a cookie). */
  public record Session(String accessToken, Instant expiresAt, IssuedRefreshToken refreshToken) {}

  private final UserRepository userRepository;
  private final ProfileRepository profileRepository;
  private final PasswordEncoder passwordEncoder;
  private final AuthenticationManager authenticationManager;
  private final JWTUtils jwtUtils;
  private final RefreshTokenService refreshTokenService;
  private final OutboxWriter outbox;
  private final AuthMetrics metrics;

  public AuthService(
      UserRepository userRepository,
      ProfileRepository profileRepository,
      PasswordEncoder passwordEncoder,
      @Qualifier("userAuthManager") AuthenticationManager authenticationManager,
      JWTUtils jwtUtils,
      RefreshTokenService refreshTokenService,
      OutboxWriter outbox,
      AuthMetrics metrics) {
    this.userRepository = userRepository;
    this.profileRepository = profileRepository;
    this.passwordEncoder = passwordEncoder;
    this.authenticationManager = authenticationManager;
    this.jwtUtils = jwtUtils;
    this.refreshTokenService = refreshTokenService;
    this.outbox = outbox;
    this.metrics = metrics;
  }

  /**
   * Creates the user and its profile together, or neither. The event for audio_service is written
   * to the outbox in the same transaction, so a registered user always has its event, and the relay
   * sends it once this has committed. If the event is ever late, audio_service fetches the user
   * from here the first time it needs them.
   */
  @Transactional
  public RegisteredUser register(
      String username, String email, String password, String displayName) {
    List<FieldIssue> issues = new ArrayList<>();
    String name = username == null ? null : username.strip();
    String mail = email == null ? null : email.strip().toLowerCase(Locale.ROOT);
    String shown = displayName == null ? null : displayName.strip();
    validate(name, mail, password, shown, issues);
    if (!issues.isEmpty()) throw new ValidationFailedException(issues);

    if (userRepository.existsByUsername(name)) throw taken(ErrorCode.USERNAME_TAKEN);
    if (userRepository.existsByEmail(mail)) throw taken(ErrorCode.EMAIL_TAKEN);

    User saved;
    try {
      saved =
          userRepository.saveAndFlush(
              new User()
                  .setUsername(name)
                  .setEmail(mail)
                  .setDisplayName(shown)
                  .setPassword(passwordEncoder.encode(password)));
    } catch (DataIntegrityViolationException e) {
      // Someone registered the same name between our check and our insert.
      throw conflictOf(e);
    }
    profileRepository.save(new Profile().setUser(saved));

    UserProfileChanged message = UserProfileChanged.of(saved.getUserId(), name, shown);
    outbox.enqueue(RabbitMQConfig.EXCHANGE, RabbitMQConfig.ROUTING_KEY, message);
    return new RegisteredUser(
        saved.getUserId(),
        saved.getUsername(),
        saved.getDisplayName(),
        saved.getCreatedAt().toInstant());
  }

  /** A wrong password and an unknown user are the same answer: INVALID_CREDENTIALS. */
  public Session login(String username, String password) {
    List<FieldIssue> issues = new ArrayList<>();
    if (username == null || username.isBlank())
      issues.add(new FieldIssue("username", "is required"));
    if (password == null || password.isEmpty())
      issues.add(new FieldIssue("password", "is required"));
    if (!issues.isEmpty()) throw new ValidationFailedException(issues);

    Authentication auth;
    try {
      auth =
          authenticationManager.authenticate(
              new UsernamePasswordAuthenticationToken(username.strip(), password));
    } catch (AuthenticationException e) {
      metrics.userLogin(false);
      throw e;
    }
    metrics.userLogin(true);
    AccountDetails account = (AccountDetails) auth.getPrincipal();
    return sessionFor(account.userId(), refreshTokenService.issue(account.userId()));
  }

  /** Uses the refresh token up and starts the next session. */
  public Session refresh(String refreshToken) {
    Rotation rotation;
    try {
      rotation = refreshTokenService.rotate(refreshToken);
    } catch (ApiException e) {
      metrics.refresh(false);
      throw e;
    }
    metrics.refresh(true);
    return sessionFor(rotation.userId(), rotation.token());
  }

  /** Never fails: a token that is not there is already logged out. */
  public void logout(String refreshToken) {
    refreshTokenService.revoke(refreshToken);
  }

  private Session sessionFor(Long userId, IssuedRefreshToken refreshToken) {
    AccessToken access = jwtUtils.generateAccessToken(userId);
    return new Session(access.token(), access.expiresAt(), refreshToken);
  }

  private static void validate(
      String username, String email, String password, String displayName, List<FieldIssue> issues) {
    if (username == null) {
      issues.add(new FieldIssue("username", "is required"));
    } else if (!USERNAME.matcher(username).matches()) {
      issues.add(
          new FieldIssue(
              "username", "must be 3 to 30 characters: letters, digits, '_', '.' or '-'"));
    }
    if (email == null) {
      issues.add(new FieldIssue("email", "is required"));
    } else if (email.length() > MAX_EMAIL_LENGTH || !EMAIL.matcher(email).matches()) {
      issues.add(
          new FieldIssue(
              "email", "must be a valid address of at most " + MAX_EMAIL_LENGTH + " characters"));
    }
    if (password == null) {
      issues.add(new FieldIssue("password", "is required"));
    } else if (password.length() < MIN_PASSWORD_LENGTH || password.length() > MAX_PASSWORD_LENGTH) {
      issues.add(
          new FieldIssue(
              "password",
              "must be " + MIN_PASSWORD_LENGTH + " to " + MAX_PASSWORD_LENGTH + " characters"));
    }
    if (displayName == null) {
      issues.add(new FieldIssue("displayName", "is required"));
    } else if (displayName.isEmpty() || displayName.length() > MAX_DISPLAY_NAME_LENGTH) {
      issues.add(
          new FieldIssue("displayName", "must be 1 to " + MAX_DISPLAY_NAME_LENGTH + " characters"));
    }
  }

  private static ApiException taken(ErrorCode code) {
    return new ApiException(code, code.defaultDetail());
  }

  private static ApiException conflictOf(DataIntegrityViolationException e) {
    String text = String.valueOf(e.getMostSpecificCause().getMessage());
    if (text.contains("uq_users_email")) return taken(ErrorCode.EMAIL_TAKEN);
    if (text.contains("uq_users_username")) return taken(ErrorCode.USERNAME_TAKEN);
    throw e;
  }
}
