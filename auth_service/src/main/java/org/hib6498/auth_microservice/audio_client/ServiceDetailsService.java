package org.hib6498.auth_microservice.audio_client;

import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

@org.springframework.stereotype.Service
public class ServiceDetailsService implements UserDetailsService {
  private final ServiceRepository serviceRepository;

  public ServiceDetailsService(ServiceRepository serviceRepository) {
    this.serviceRepository = serviceRepository;
  }

  @Override
  public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
    return serviceRepository
        .findByClientId(username)
        .orElseThrow(() -> new UsernameNotFoundException("No such service found"));
  }
}
