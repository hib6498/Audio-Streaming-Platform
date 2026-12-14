/**
 * The request and response records of the {@code playlist} module (API contract, section 4). Other
 * modules that answer with a playlist, such as {@code browse}, use {@code PlaylistResponse}.
 * Exposed to other modules as the named interface {@code dtos}.
 */
@NamedInterface("dtos")
package org.hib6498.audio_streaming.playlist.dtos;

import org.springframework.modulith.NamedInterface;
