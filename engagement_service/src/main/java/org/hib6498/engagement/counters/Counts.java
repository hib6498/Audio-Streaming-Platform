package org.hib6498.engagement.counters;

public record Counts(long likes, long plays) {
  public static final Counts NONE = new Counts(0, 0);
}
