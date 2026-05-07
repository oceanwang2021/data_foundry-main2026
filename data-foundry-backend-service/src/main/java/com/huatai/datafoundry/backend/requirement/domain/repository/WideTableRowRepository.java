package com.huatai.datafoundry.backend.requirement.domain.repository;

import com.huatai.datafoundry.backend.requirement.domain.model.WideTableRow;
import java.util.List;

public interface WideTableRowRepository {
  WideTableRow get(String wideTableId, Integer rowId);

  List<WideTableRow> listByWideTable(String wideTableId);

  List<WideTableRow> listByRequirement(String requirementId);

  int upsertBatch(List<WideTableRow> rows);

  int updateValues(String wideTableId, Integer rowId, String rowStatus, String indicatorValuesJson, String systemValuesJson);
}
