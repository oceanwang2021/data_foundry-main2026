package com.huatai.datafoundry.backend.project.infrastructure.db;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

@Component
public class ProjectsSchemaAutoMigrator implements ApplicationRunner {
  private static final Logger log = LoggerFactory.getLogger(ProjectsSchemaAutoMigrator.class);

  private final DataSource dataSource;
  private final boolean enabled;

  public ProjectsSchemaAutoMigrator(
      DataSource dataSource,
      @Value("${datafoundry.db.auto-migrate:false}") boolean enabled) {
    this.dataSource = dataSource;
    this.enabled = enabled;
  }

  @Override
  public void run(ApplicationArguments args) {
    if (!enabled) {
      return;
    }

    try (Connection conn = dataSource.getConnection()) {
      if (tableExists(conn, "projects")) {
        ensureColumn(
            conn,
            "projects",
            "created_by",
            "ALTER TABLE projects ADD COLUMN created_by VARCHAR(255) NOT NULL DEFAULT '' AFTER name");
      } else {
        log.warn("[db-auto-migrate] projects table not found; skip projects patches.");
      }

      if (tableExists(conn, "wide_table_rows")) {
        ensureColumn(
            conn,
            "wide_table_rows",
            "created_at",
            "ALTER TABLE wide_table_rows ADD COLUMN created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP");
        ensureColumn(
            conn,
            "wide_table_rows",
            "updated_at",
            "ALTER TABLE wide_table_rows ADD COLUMN updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP");
      } else {
        log.warn("[db-auto-migrate] wide_table_rows table not found; skip wide_table_rows patches.");
      }
    } catch (Exception ex) {
      log.error("[db-auto-migrate] failed: {}", ex.getMessage(), ex);
    }
  }

  private static void ensureColumn(
      Connection conn, String tableName, String columnName, String alterSql) throws Exception {
    if (columnExists(conn, tableName, columnName)) {
      log.info("[db-auto-migrate] {}.{} exists; skip.", tableName, columnName);
      return;
    }

    log.warn("[db-auto-migrate] applying: add {}.{} ...", tableName, columnName);
    try (PreparedStatement ps = conn.prepareStatement(alterSql)) {
      ps.execute();
    }
    log.warn("[db-auto-migrate] applied: {}.{} added.", tableName, columnName);
  }

  private static boolean tableExists(Connection conn, String tableName) {
    try (PreparedStatement ps =
        conn.prepareStatement(
            "SELECT COUNT(1) FROM information_schema.tables "
                + "WHERE table_schema = DATABASE() AND table_name = ?")) {
      ps.setString(1, tableName);
      try (ResultSet rs = ps.executeQuery()) {
        return rs.next() && rs.getInt(1) > 0;
      }
    } catch (Exception ex) {
      return false;
    }
  }

  private static boolean columnExists(Connection conn, String tableName, String columnName) {
    try (PreparedStatement ps =
        conn.prepareStatement(
            "SELECT COUNT(1) FROM information_schema.columns "
                + "WHERE table_schema = DATABASE() AND table_name = ? AND column_name = ?")) {
      ps.setString(1, tableName);
      ps.setString(2, columnName);
      try (ResultSet rs = ps.executeQuery()) {
        return rs.next() && rs.getInt(1) > 0;
      }
    } catch (Exception ex) {
      return false;
    }
  }
}
