package org.hib6498.audio_streaming.cache;

/** For tests of things that use the cache but are not about it. */
public final class Uncached {
  private Uncached() {}

  /** Always loads. It has no Redis, so only reads are allowed. */
  public static ResponseCache responses() {
    return new ResponseCache(null, null, null, null, false);
  }
}
