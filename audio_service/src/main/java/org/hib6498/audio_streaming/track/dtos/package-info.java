/**
 * The request and response records of the {@code track} module (API contract, section 4). Other
 * modules that answer with a track, such as {@code browse}, use {@code TrackResponse}. Exposed to
 * other modules as the named interface {@code dtos}.
 */
@NamedInterface("dtos")
package org.hib6498.audio_streaming.track.dtos;

import org.springframework.modulith.NamedInterface;
