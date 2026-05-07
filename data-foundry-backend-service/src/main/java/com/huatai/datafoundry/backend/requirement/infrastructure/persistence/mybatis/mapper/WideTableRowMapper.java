package com.huatai.datafoundry.backend.requirement.infrastructure.persistence.mybatis.mapper;

import com.huatai.datafoundry.backend.requirement.infrastructure.persistence.mybatis.record.WideTableRowRecord;
import java.util.List;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface WideTableRowMapper {

  @Select(
      "select wide_table_id, row_id, sort_order, requirement_id, schema_version, plan_version, row_status, "
          + "dimension_values_json, business_date, row_binding_key, indicator_values_json, system_values_json, "
          + "created_at, updated_at "
          + "from wide_table_rows "
          + "where wide_table_id = #{wideTableId} and row_id = #{rowId} "
          + "limit 1")
  WideTableRowRecord get(@Param("wideTableId") String wideTableId, @Param("rowId") Integer rowId);

  @Select(
      "select wide_table_id, row_id, sort_order, requirement_id, schema_version, plan_version, row_status, "
          + "dimension_values_json, business_date, row_binding_key, indicator_values_json, system_values_json, "
          + "created_at, updated_at "
          + "from wide_table_rows "
          + "where wide_table_id = #{wideTableId} "
          + "order by sort_order asc, row_id asc")
  List<WideTableRowRecord> listByWideTable(@Param("wideTableId") String wideTableId);

  @Select(
      "select wide_table_id, row_id, sort_order, requirement_id, schema_version, plan_version, row_status, "
          + "dimension_values_json, business_date, row_binding_key, indicator_values_json, system_values_json, "
          + "created_at, updated_at "
          + "from wide_table_rows "
          + "where requirement_id = #{requirementId} "
          + "order by wide_table_id asc, sort_order asc, row_id asc")
  List<WideTableRowRecord> listByRequirement(@Param("requirementId") String requirementId);

  @Insert({
      "<script>",
      "insert into wide_table_rows (",
      "  wide_table_id, row_id, sort_order, requirement_id, schema_version, plan_version, row_status,",
      "  dimension_values_json, business_date, row_binding_key, indicator_values_json, system_values_json",
      ") values ",
      "  <foreach collection='records' item='r' separator=','>",
      "    (#{r.wideTableId}, #{r.rowId}, #{r.sortOrder}, #{r.requirementId}, #{r.schemaVersion}, #{r.planVersion}, #{r.rowStatus},",
      "     #{r.dimensionValuesJson}, #{r.businessDate}, #{r.rowBindingKey}, #{r.indicatorValuesJson}, #{r.systemValuesJson})",
      "  </foreach>",
      "on duplicate key update ",
      "  sort_order = values(sort_order),",
      "  requirement_id = values(requirement_id),",
      "  schema_version = values(schema_version),",
      "  plan_version = values(plan_version),",
      "  row_status = values(row_status),",
      "  dimension_values_json = values(dimension_values_json),",
      "  business_date = values(business_date),",
      "  row_binding_key = values(row_binding_key),",
      "  indicator_values_json = coalesce(values(indicator_values_json), indicator_values_json),",
      "  system_values_json = coalesce(values(system_values_json), system_values_json),",
      "  updated_at = current_timestamp",
      "</script>",
  })
  int upsertBatch(@Param("records") List<WideTableRowRecord> records);

  @Update(
      "update wide_table_rows set row_status = #{rowStatus}, indicator_values_json = #{indicatorValuesJson}, "
          + "system_values_json = #{systemValuesJson}, updated_at = current_timestamp "
          + "where wide_table_id = #{wideTableId} and row_id = #{rowId}")
  int updateValues(
      @Param("wideTableId") String wideTableId,
      @Param("rowId") Integer rowId,
      @Param("rowStatus") String rowStatus,
      @Param("indicatorValuesJson") String indicatorValuesJson,
      @Param("systemValuesJson") String systemValuesJson);
}
