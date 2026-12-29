package org.hib6498.engagement.catalog;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Single statements, so concurrent and repeated messages need no locking. */
@Repository
public class CatalogRepository {
  private final JdbcTemplate jdbc;

  public CatalogRepository(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  public void present(CatalogType type, long id) {
    jdbc.update(
        "INSERT INTO catalog_item (type, id) VALUES (?, ?) ON CONFLICT (type, id) DO NOTHING",
        type.name(),
        id);
  }

  /** Also records ids never seen before: the deletion may overtake the creation. */
  public void deleted(CatalogType type, long id) {
    jdbc.update(
        "INSERT INTO catalog_item (type, id, deleted) VALUES (?, ?, true)"
            + " ON CONFLICT (type, id) DO UPDATE SET deleted = true, updated_at = now()",
        type.name(),
        id);
  }

  /**
   * Like {@link #exists}, but keeps the item from being deleted until the caller's transaction ends.
   */
  public boolean lockPresent(CatalogType type, long id) {
    return !jdbc.queryForList(
            "SELECT id FROM catalog_item WHERE type = ? AND id = ? AND NOT deleted FOR SHARE",
            Long.class,
            type.name(),
            id)
        .isEmpty();
  }

  public boolean exists(CatalogType type, long id) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT EXISTS (SELECT 1 FROM catalog_item"
                + " WHERE type = ? AND id = ? AND NOT deleted)",
            Boolean.class,
            type.name(),
            id));
  }
}
