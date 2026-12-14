/**
 * What the {@code track} module publishes of its domain: the lifecycle status and the exceptions
 * its use cases throw, which other modules show to callers or catch. Exposed to other modules as
 * the named interface {@code domain}; the rest of the module stays internal.
 */
@NamedInterface("domain")
package org.hib6498.audio_streaming.track.domain;

import org.springframework.modulith.NamedInterface;
