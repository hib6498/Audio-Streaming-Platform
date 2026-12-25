package org.hib6498.auth_microservice.user;

import java.util.List;

/**
 * One page of users in ascending id order. {@code nextAfterId} is where the next page starts (the
 * last id of this one), or null when there are no more users.
 */
public record UserPage(List<UserAccount> users, Long nextAfterId) {}
