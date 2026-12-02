package org.hib6498.audio_streaming.api;

import org.hib6498.audio_streaming.exceptions.ApiException;
import org.hib6498.audio_streaming.exceptions.ErrorCode;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

public record PageParams(int page, int size) {
  public static final int DEFAULT_SIZE = 20;
  public static final int MAX_SIZE = 100;

  /** Use with {@code @RequestParam(required = false) Integer page, Integer size}. */
  public static PageParams of(Integer page, Integer size) {
    int resolvedPage = page == null ? 0 : page;
    if (resolvedPage < 0) {
      throw new ApiException(ErrorCode.MALFORMED_REQUEST, "'page' must be 0 or greater.");
    }
    int resolvedSize = size == null ? DEFAULT_SIZE : size;
    if (resolvedSize < 1) {
      throw new ApiException(ErrorCode.MALFORMED_REQUEST, "'size' must be 1 or greater.");
    }
    return new PageParams(resolvedPage, Math.min(resolvedSize, MAX_SIZE));
  }

  public Pageable toPageable(Sort sort) {
    return PageRequest.of(page, size, sort);
  }
}
