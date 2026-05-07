package com.huatai.datafoundry.backend.targettable.application.query.service;

import com.huatai.datafoundry.backend.targettable.application.query.dto.TargetTableColumnReadDto;
import com.huatai.datafoundry.backend.targettable.application.query.dto.TargetTableReadDto;
import java.sql.Connection;
import java.sql.ResultSetMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.LinkedHashMap;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Locale;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class TargetTableQueryService {
  private static final Pattern SAFE_TABLE_NAME = Pattern.compile("^[A-Za-z0-9_]+$");
  private static final Pattern BLOCKED_SQL_TOKEN =
      Pattern.compile("(?i)\\b(insert|update|delete|drop|alter|truncate|create|replace|merge|call|grant|revoke)\\b");

  private final DataSource dataSource;
  private final String targetSchema;

  public TargetTableQueryService(
      DataSource dataSource,
      @Value("${datafoundry.target-tables.schema:target_tables}") String targetSchema) {
    this.dataSource = dataSource;
    this.targetSchema = targetSchema;
  }

  public List<TargetTableReadDto> listTables(String keyword) {
    String kw = keyword == null ? "" : keyword.trim();
    boolean hasKw = !kw.isEmpty();

    String sql =
        "SELECT table_name, table_comment, create_time, update_time "
            + "FROM information_schema.tables "
            + "WHERE table_schema = ? AND table_type = 'BASE TABLE' "
            + (hasKw ? "AND (table_name LIKE ? OR table_comment LIKE ?) " : "")
            + "ORDER BY table_name";

    List<TargetTableReadDto> result = new ArrayList<>();
    try (Connection conn = dataSource.getConnection();
        PreparedStatement ps = conn.prepareStatement(sql)) {
      int idx = 1;
      ps.setString(idx++, targetSchema);
      if (hasKw) {
        String like = "%" + kw + "%";
        ps.setString(idx++, like);
        ps.setString(idx++, like);
      }
      try (ResultSet rs = ps.executeQuery()) {
        while (rs.next()) {
          TargetTableReadDto dto = new TargetTableReadDto();
          dto.setTableName(rs.getString("table_name"));
          dto.setTableComment(rs.getString("table_comment"));
          dto.setCreateTime(rs.getObject("create_time"));
          dto.setUpdateTime(rs.getObject("update_time"));
          result.add(dto);
        }
      }
    } catch (Exception ex) {
      throw new IllegalStateException("Failed to list target tables from schema: " + targetSchema, ex);
    }
    return result;
  }

  public List<TargetTableColumnReadDto> listColumns(String tableName) {
    if (tableName == null || !SAFE_TABLE_NAME.matcher(tableName).matches()) {
      return Collections.emptyList();
    }

    String sql =
        "SELECT column_name, data_type, column_type, is_nullable, column_comment, ordinal_position "
            + "FROM information_schema.columns "
            + "WHERE table_schema = ? AND table_name = ? "
            + "ORDER BY ordinal_position";

    List<TargetTableColumnReadDto> result = new ArrayList<>();
    try (Connection conn = dataSource.getConnection();
        PreparedStatement ps = conn.prepareStatement(sql)) {
      ps.setString(1, targetSchema);
      ps.setString(2, tableName);
      try (ResultSet rs = ps.executeQuery()) {
        while (rs.next()) {
          TargetTableColumnReadDto dto = new TargetTableColumnReadDto();
          dto.setColumnName(rs.getString("column_name"));
          dto.setDataType(rs.getString("data_type"));
          dto.setColumnType(rs.getString("column_type"));
          dto.setIsNullable(rs.getString("is_nullable"));
          dto.setColumnComment(rs.getString("column_comment"));
          dto.setOrdinalPosition(rs.getInt("ordinal_position"));
          result.add(dto);
        }
      }
    } catch (Exception ex) {
      throw new IllegalStateException(
          "Failed to list columns for target table: " + targetSchema + "." + tableName, ex);
    }
    return result;
  }

  public List<Map<String, Object>> previewRows(String tableName, String sql, Integer limit) {
    if (tableName == null || !SAFE_TABLE_NAME.matcher(tableName).matches()) {
      return Collections.emptyList();
    }
    String safeSql = normalizePreviewSql(tableName, sql, limit);

    List<Map<String, Object>> rows = new ArrayList<>();
    try (Connection conn = dataSource.getConnection()) {
      conn.setReadOnly(true);
      try {
        conn.setCatalog(targetSchema);
      } catch (Exception ignored) {
        // Some drivers do not support catalog switching; fully qualified table names still work.
      }
      try (PreparedStatement ps = conn.prepareStatement(safeSql)) {
      try (ResultSet rs = ps.executeQuery()) {
        ResultSetMetaData meta = rs.getMetaData();
        int columnCount = meta.getColumnCount();
        while (rs.next()) {
          Map<String, Object> row = new LinkedHashMap<>();
          for (int i = 1; i <= columnCount; i++) {
            String label = meta.getColumnLabel(i);
            if (label == null || label.trim().isEmpty()) {
              label = meta.getColumnName(i);
            }
            row.put(label, rs.getObject(i));
          }
          rows.add(row);
        }
      }
      }
    } catch (Exception ex) {
      throw new IllegalStateException("Failed to preview target table rows: " + tableName, ex);
    }
    return rows;
  }

  private String normalizePreviewSql(String tableName, String sql, Integer limit) {
    String trimmed = sql == null ? "" : sql.trim();
    if (trimmed.isEmpty()) {
      trimmed = "select * from `" + tableName + "`";
    }
    String lower = trimmed.toLowerCase(Locale.ROOT);
    if (!lower.startsWith("select ")) {
      throw new IllegalArgumentException("Only SELECT SQL is supported");
    }
    if (trimmed.contains(";") || trimmed.contains("--") || trimmed.contains("/*") || BLOCKED_SQL_TOKEN.matcher(trimmed).find()) {
      throw new IllegalArgumentException("Unsafe SQL token is not supported");
    }

    String plainTablePattern = "(?i)\\bfrom\\s+`?" + Pattern.quote(tableName) + "`?\\b";
    String qualifiedTablePattern =
        "(?i)\\bfrom\\s+`?" + Pattern.quote(targetSchema) + "`?\\.`?" + Pattern.quote(tableName) + "`?\\b";
    if (!Pattern.compile(plainTablePattern).matcher(trimmed).find()
        && !Pattern.compile(qualifiedTablePattern).matcher(trimmed).find()) {
      throw new IllegalArgumentException("SQL must query the selected target table");
    }

    int safeLimit = limit == null ? 200 : Math.max(1, Math.min(limit.intValue(), 500));
    if (Pattern.compile("(?i)\\blimit\\s+\\d+\\b").matcher(trimmed).find()) {
      return trimmed;
    }
    return trimmed + " limit " + safeLimit;
  }
}
