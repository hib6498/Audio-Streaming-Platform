package org.hib6498.engagement.plays;

import java.util.UUID;

/** {@code playId} is chosen by the client, once per listen, and repeated when it retries. */
public record PlayRequest(Long trackId, UUID playId) {}
