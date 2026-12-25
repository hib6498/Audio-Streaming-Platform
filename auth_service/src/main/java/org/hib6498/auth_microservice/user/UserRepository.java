package org.hib6498.auth_microservice.user;

import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface UserRepository extends JpaRepository<User, Long> {
  Optional<User> findByUsernameOrEmail(String username, String email);

  boolean existsByUsername(String username);

  boolean existsByEmail(String email);

  List<User> findAllByUserIdIn(List<Long> ids);

  /** The users after an id, oldest id first, as many as the page asks for. */
  List<User> findByUserIdGreaterThanOrderByUserIdAsc(Long userId, Pageable page);
}
