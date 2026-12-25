package org.hib6498.auth_microservice.user;

import java.util.List;

public record UserLookupResult(List<UserAccount> users, List<Long> remaining) {}
