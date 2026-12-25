package org.hib6498.audio_streaming.search;

import java.util.List;
import org.hib6498.audio_streaming.track.dtos.TrackResponse;
import org.hib6498.audio_streaming.user.UserRef;

public record SearchSuggestions(List<TrackResponse> tracks, List<UserRef> artists) {}
