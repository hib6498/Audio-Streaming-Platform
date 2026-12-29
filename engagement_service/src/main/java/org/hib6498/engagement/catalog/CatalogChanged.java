package org.hib6498.engagement.catalog;

/** See {@code contracts/events/README.md}. */
public record CatalogChanged(Integer schemaVersion, String type, Long id) {
  public static final int SCHEMA_VERSION = 1;
}
