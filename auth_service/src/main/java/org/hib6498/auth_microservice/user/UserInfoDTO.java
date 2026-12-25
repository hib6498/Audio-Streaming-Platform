package org.hib6498.auth_microservice.user;

public record UserInfoDTO(Long userId, String displayName, String username, String profilePic) {}
