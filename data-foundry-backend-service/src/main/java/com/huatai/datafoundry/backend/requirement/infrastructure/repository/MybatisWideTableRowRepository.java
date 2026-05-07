package com.huatai.datafoundry.backend.requirement.infrastructure.repository;

import com.huatai.datafoundry.backend.requirement.domain.model.WideTableRow;
import com.huatai.datafoundry.backend.requirement.domain.repository.WideTableRowRepository;
import com.huatai.datafoundry.backend.requirement.infrastructure.persistence.mybatis.mapper.WideTableRowMapper;
import com.huatai.datafoundry.backend.requirement.infrastructure.persistence.mybatis.record.WideTableRowRecord;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Repository;

@Repository
public class MybatisWideTableRowRepository implements WideTableRowRepository {
  private final WideTableRowMapper wideTableRowMapper;

  public MybatisWideTableRowRepository(WideTableRowMapper wideTableRowMapper) {
    this.wideTableRowMapper = wideTableRowMapper;
  }

  @Override
  public WideTableRow get(String wideTableId, Integer rowId) {
    WideTableRowRecord record = wideTableRowMapper.get(wideTableId, rowId);
    return record != null ? toDomain(record) : null;
  }

  @Override
  public List<WideTableRow> listByWideTable(String wideTableId) {
    return toDomainList(wideTableRowMapper.listByWideTable(wideTableId));
  }

  @Override
  public List<WideTableRow> listByRequirement(String requirementId) {
    return toDomainList(wideTableRowMapper.listByRequirement(requirementId));
  }

  @Override
  public int upsertBatch(List<WideTableRow> rows) {
    if (rows == null || rows.isEmpty()) return 0;
    List<WideTableRowRecord> records = new ArrayList<WideTableRowRecord>(rows.size());
    for (WideTableRow row : rows) {
      if (row != null) {
        records.add(toRecord(row));
      }
    }
    if (records.isEmpty()) return 0;
    return wideTableRowMapper.upsertBatch(records);
  }

  @Override
  public int updateValues(
      String wideTableId, Integer rowId, String rowStatus, String indicatorValuesJson, String systemValuesJson) {
    return wideTableRowMapper.updateValues(wideTableId, rowId, rowStatus, indicatorValuesJson, systemValuesJson);
  }

  private static List<WideTableRow> toDomainList(List<WideTableRowRecord> records) {
    if (records == null) return new ArrayList<WideTableRow>();
    List<WideTableRow> out = new ArrayList<WideTableRow>(records.size());
    for (WideTableRowRecord record : records) {
      if (record != null) out.add(toDomain(record));
    }
    return out;
  }

  private static WideTableRow toDomain(WideTableRowRecord record) {
    WideTableRow row = new WideTableRow();
    row.setWideTableId(record.getWideTableId());
    row.setRowId(record.getRowId());
    row.setSortOrder(record.getSortOrder());
    row.setRequirementId(record.getRequirementId());
    row.setSchemaVersion(record.getSchemaVersion());
    row.setPlanVersion(record.getPlanVersion());
    row.setRowStatus(record.getRowStatus());
    row.setDimensionValuesJson(record.getDimensionValuesJson());
    row.setBusinessDate(record.getBusinessDate());
    row.setRowBindingKey(record.getRowBindingKey());
    row.setIndicatorValuesJson(record.getIndicatorValuesJson());
    row.setSystemValuesJson(record.getSystemValuesJson());
    row.setCreatedAt(record.getCreatedAt());
    row.setUpdatedAt(record.getUpdatedAt());
    return row;
  }

  private static WideTableRowRecord toRecord(WideTableRow row) {
    WideTableRowRecord record = new WideTableRowRecord();
    record.setWideTableId(row.getWideTableId());
    record.setRowId(row.getRowId());
    record.setSortOrder(row.getSortOrder());
    record.setRequirementId(row.getRequirementId());
    record.setSchemaVersion(row.getSchemaVersion());
    record.setPlanVersion(row.getPlanVersion());
    record.setRowStatus(row.getRowStatus());
    record.setDimensionValuesJson(row.getDimensionValuesJson());
    record.setBusinessDate(row.getBusinessDate());
    record.setRowBindingKey(row.getRowBindingKey());
    record.setIndicatorValuesJson(row.getIndicatorValuesJson());
    record.setSystemValuesJson(row.getSystemValuesJson());
    record.setCreatedAt(row.getCreatedAt());
    record.setUpdatedAt(row.getUpdatedAt());
    return record;
  }
}
