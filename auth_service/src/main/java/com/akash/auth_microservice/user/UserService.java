package com.akash.auth_microservice.user;

import com.akash.auth_microservice.exceptions.ApiException;
import com.akash.auth_microservice.exceptions.ErrorCode;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service
public class UserService implements UserDetailsService {
  private final UserRepository userRepository;

  public UserService(UserRepository userRepository) {
    this.userRepository = userRepository;
  }

  public boolean exists(Long id) {
    return userRepository.existsById(id);
  }

  public UserAccount loadUserById(Long id) {
    return userRepository
        .findById(id)
        .map(UserAccount::of)
        .orElseThrow(() ->
            new ApiException(ErrorCode.USER_NOT_FOUND, ErrorCode.USER_NOT_FOUND.defaultDetail()));
  }

  /** A login name is a username or an email address (emails are stored lower-cased). */
  @Override
  public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
    String name = username.strip();
    return userRepository
        .findByUsernameOrEmail(name, name.toLowerCase(Locale.ROOT))
        .map(user -> new AccountDetails(user.getUserId(), user.getUsername(), user.getPassword()))
        .orElseThrow(() -> new UsernameNotFoundException("No such user"));
  }

  public UserLookupResult loadUsersByIds(List<Long> ids) {
    Set<Long> remaining = new HashSet<>(ids);
    List<User> found = userRepository.findAllById(ids);
    for (User user : found) {
      remaining.remove(user.getUserId());
    }
    return new UserLookupResult(
        found.stream().map(UserAccount::of).toList(), new ArrayList<>(remaining));
  }
}
