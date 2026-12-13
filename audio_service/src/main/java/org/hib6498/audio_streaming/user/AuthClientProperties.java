package org.hib6498.audio_streaming.user;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * How patient audio_service is with auth_service (prefix {@code auth.client}). Every call has a
 * bound, so a slow or dead auth_service costs a request a few seconds, never a thread forever.
 *
 * @param connectTimeout time to open a connection
 * @param readTimeout time to wait for an answer once the request is sent
 * @param retryBackoff pause before the one retry of a lookup that failed in a way worth retrying
 * @param loginFailureBackoff after a failed login, how long to answer "unavailable" at once instead
 *     of trying again (so a burst of requests does not become a burst of failing logins)
 */
@ConfigurationProperties(prefix = "auth.client")
public record AuthClientProperties(
    @DefaultValue("2s") Duration connectTimeout,
    @DefaultValue("3s") Duration readTimeout,
    @DefaultValue("200ms") Duration retryBackoff,
    @DefaultValue("5s") Duration loginFailureBackoff) {}
