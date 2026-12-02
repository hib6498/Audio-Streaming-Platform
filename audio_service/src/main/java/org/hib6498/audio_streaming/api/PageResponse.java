package org.hib6498.audio_streaming.api;

import java.util.List;
import java.util.function.Function;
import org.springframework.data.domain.Page;

/** The envelope of every list endpoint. */
public record PageResponse<T>(List<T> items, int page, int size, long totalItems, int totalPages) {

  public static <S, T> PageResponse<T> from(Page<S> page, Function<S, T> mapper) {
    return new PageResponse<>(
        page.getContent().stream().map(mapper).toList(),
        page.getNumber(),
        page.getSize(),
        page.getTotalElements(),
        page.getTotalPages());
  }

  public static <T> PageResponse<T> from(Page<T> page) {
    return from(page, Function.identity());
  }
}
