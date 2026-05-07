package com.huatai.datafoundry.backend.task.application.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.huatai.datafoundry.backend.requirement.domain.model.Requirement;
import com.huatai.datafoundry.backend.requirement.domain.model.WideTable;
import com.huatai.datafoundry.backend.requirement.domain.model.WideTableRow;
import com.huatai.datafoundry.backend.requirement.domain.repository.RequirementRepository;
import com.huatai.datafoundry.backend.requirement.domain.repository.WideTableRowRepository;
import com.huatai.datafoundry.backend.task.domain.model.FetchTask;
import com.huatai.datafoundry.backend.task.domain.model.TaskGroup;
import com.huatai.datafoundry.backend.task.domain.repository.FetchTaskRepository;
import com.huatai.datafoundry.backend.task.domain.repository.TaskGroupRepository;
import com.huatai.datafoundry.backend.task.domain.service.TaskPlanDomainService;
import com.huatai.datafoundry.backend.task.domain.service.TaskPlanDomainService.DimensionRange;
import com.huatai.datafoundry.backend.task.domain.service.TaskPlanDomainService.FetchTaskDraft;
import com.huatai.datafoundry.backend.task.domain.service.TaskPlanDomainService.IndicatorGroup;
import com.huatai.datafoundry.backend.task.domain.service.TaskPlanDomainService.PlanFetchTasksInput;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class TrialRunAppService {
  private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<Map<String, Object>>() {};
  private static final TypeReference<List<Map<String, Object>>> LIST_MAP_TYPE =
      new TypeReference<List<Map<String, Object>>>() {};

  private final RequirementRepository requirementRepository;
  private final TaskGroupRepository taskGroupRepository;
  private final FetchTaskRepository fetchTaskRepository;
  private final WideTableRowRepository wideTableRowRepository;
  private final TaskPlanDomainService taskPlanDomainService;
  private final ObjectMapper objectMapper;

  public TrialRunAppService(
      RequirementRepository requirementRepository,
      TaskGroupRepository taskGroupRepository,
      FetchTaskRepository fetchTaskRepository,
      WideTableRowRepository wideTableRowRepository,
      TaskPlanDomainService taskPlanDomainService,
      ObjectMapper objectMapper) {
    this.requirementRepository = requirementRepository;
    this.taskGroupRepository = taskGroupRepository;
    this.fetchTaskRepository = fetchTaskRepository;
    this.wideTableRowRepository = wideTableRowRepository;
    this.taskPlanDomainService = taskPlanDomainService;
    this.objectMapper = objectMapper;
  }

  @Transactional
  public Map<String, Object> createTrialRun(String requirementId, Map<String, Object> body) {
    Requirement requirement = requirementRepository.getById(requirementId);
    if (requirement == null) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Requirement not found");
    }
    String wideTableId = asString(body != null ? body.get("wideTableId") : null);
    if (wideTableId == null) {
      wideTableId = asString(body != null ? body.get("wide_table_id") : null);
    }
    if (wideTableId == null || wideTableId.trim().length() == 0) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "wideTableId is required");
    }
    WideTable wideTable = requirementRepository.getWideTableByIdForRequirement(requirementId, wideTableId);
    if (wideTable == null) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Wide table not found");
    }

    int maxRows = Math.max(1, Math.min(asInt(body != null ? body.get("maxRows") : null, asInt(body != null ? body.get("max_rows") : null, 20)), 100));
    String token = String.valueOf(System.currentTimeMillis());
    String batchId = "batch_trial_" + token;
    List<String> businessDates = stringList(body != null ? body.get("businessDates") : null);
    if (businessDates.isEmpty()) {
      businessDates = stringList(body != null ? body.get("business_dates") : null);
    }
    if (businessDates.isEmpty()) {
      businessDates = Collections.singletonList("snapshot");
    }

    Map<String, List<String>> selectedDimensions = selectedDimensionValues(body);
    List<IndicatorGroup> indicatorGroups = parseIndicatorGroups(wideTable);
    if (indicatorGroups.isEmpty()) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No indicator group configured");
    }
    List<WideTableRow> persistedRows = filterPersistedRows(
        wideTableRowRepository.listByWideTable(wideTableId), businessDates, selectedDimensions, maxRows);
    if (!persistedRows.isEmpty()) {
      return createTrialRunFromRows(requirementId, wideTable, batchId, token, persistedRows, indicatorGroups);
    }

    List<DimensionRange> dimensions = buildDimensions(wideTable, selectedDimensions);

    List<TaskGroup> taskGroups = new ArrayList<TaskGroup>();
    List<FetchTask> fetchTasks = new ArrayList<FetchTask>();
    int groupSort = 0;
    for (String businessDate : businessDates) {
      for (IndicatorGroup group : indicatorGroups) {
        String taskGroupId = "tg_trial_" + wideTableId + "_" + sanitize(businessDate) + "_" + group.id + "_" + token;
        PlanFetchTasksInput input = new PlanFetchTasksInput();
        input.taskGroupId = taskGroupId;
        input.businessDate = businessDate;
        input.planVersion = 1;
        input.schemaVersion = wideTable.getSchemaVersion() != null ? wideTable.getSchemaVersion() : 1;
        input.partitionKey = group.id;
        input.dimensions = dimensions;
        input.indicatorGroups = indicatorGroups;

        List<FetchTaskDraft> drafts = taskPlanDomainService.planFetchTasks(input);
        if (drafts.size() > maxRows) {
          drafts = drafts.subList(0, maxRows);
        }

        TaskGroup taskGroup = new TaskGroup();
        taskGroup.setId(taskGroupId);
        taskGroup.setSortOrder(groupSort++);
        taskGroup.setRequirementId(requirementId);
        taskGroup.setWideTableId(wideTableId);
        taskGroup.setBatchId(batchId);
        taskGroup.setBusinessDate(businessDate);
        taskGroup.setSourceType("trial");
        taskGroup.setStatus("pending");
        taskGroup.setPlanVersion(1);
        taskGroup.setGroupKind("baseline");
        taskGroup.setPartitionType("shard");
        taskGroup.setPartitionKey(group.id);
        taskGroup.setPartitionLabel(group.name);
        taskGroup.setTotalTasks(drafts.size());
        taskGroup.setCompletedTasks(0);
        taskGroup.setFailedTasks(0);
        taskGroup.setTriggeredBy("trial");
        taskGroups.add(taskGroup);

        int sort = 0;
        for (FetchTaskDraft draft : drafts) {
          FetchTask task = new FetchTask();
          task.setId(draft.id);
          task.setSortOrder(sort++);
          task.setRequirementId(requirementId);
          task.setWideTableId(wideTableId);
          task.setTaskGroupId(taskGroupId);
          task.setBatchId(batchId);
          task.setRowId(draft.rowId);
          task.setIndicatorGroupId(draft.indicatorGroupId);
          task.setIndicatorGroupName(draft.indicatorGroupName);
          task.setName(draft.name);
          task.setSchemaVersion(draft.schemaVersion);
          task.setExecutionMode("trial");
          task.setIndicatorKeysJson(writeJson(draft.indicatorKeys));
          task.setDimensionValuesJson(writeJson(draft.dimensionValues));
          task.setBusinessDate(draft.businessDate);
          task.setStatus("pending");
          task.setCanRerun(true);
          task.setPlanVersion(1);
          task.setRowBindingKey(draft.rowBindingKey);
          fetchTasks.add(task);
        }
      }
    }

    taskGroupRepository.upsertBatch(taskGroups);
    fetchTaskRepository.upsertBatch(fetchTasks);

    Map<String, Object> out = new LinkedHashMap<String, Object>();
    out.put("batch", buildBatch(batchId, wideTable));
    out.put("task_groups", toTaskGroupDtos(taskGroups));
    out.put("fetch_tasks", toFetchTaskDtos(fetchTasks));
    out.put("row_count", Math.min(maxRows, Math.max(1, taskPlanDomainService.calculateDimensionCombinationCount(dimensions))) * businessDates.size());
    out.put("task_count", fetchTasks.size());
    return out;
  }

  private Map<String, Object> createTrialRunFromRows(
      String requirementId,
      WideTable wideTable,
      String batchId,
      String token,
      List<WideTableRow> rows,
      List<IndicatorGroup> indicatorGroups) {
    List<TaskGroup> taskGroups = new ArrayList<TaskGroup>();
    List<FetchTask> fetchTasks = new ArrayList<FetchTask>();
    int groupSort = 0;
    for (IndicatorGroup group : indicatorGroups) {
      String taskGroupId = "tg_trial_" + wideTable.getId() + "_" + group.id + "_" + token;
      TaskGroup taskGroup = new TaskGroup();
      taskGroup.setId(taskGroupId);
      taskGroup.setSortOrder(groupSort++);
      taskGroup.setRequirementId(requirementId);
      taskGroup.setWideTableId(wideTable.getId());
      taskGroup.setBatchId(batchId);
      taskGroup.setBusinessDate(null);
      taskGroup.setSourceType("trial");
      taskGroup.setStatus("pending");
      taskGroup.setPlanVersion(resolvePlanVersion(rows));
      taskGroup.setGroupKind("baseline");
      taskGroup.setPartitionType("sample_rows");
      taskGroup.setPartitionKey(group.id);
      taskGroup.setPartitionLabel(group.name);
      taskGroup.setTotalTasks(rows.size());
      taskGroup.setCompletedTasks(0);
      taskGroup.setFailedTasks(0);
      taskGroup.setTriggeredBy("trial");
      taskGroups.add(taskGroup);

      int sort = 0;
      for (WideTableRow row : rows) {
        Map<String, String> dimensions = parseStringMap(row.getDimensionValuesJson());
        String businessDate = row.getBusinessDate();
        FetchTask task = new FetchTask();
        task.setId(taskPlanDomainService.buildFetchTaskId(taskGroupId, group.id, row.getRowId().intValue()));
        task.setSortOrder(sort++);
        task.setRequirementId(requirementId);
        task.setWideTableId(wideTable.getId());
        task.setTaskGroupId(taskGroupId);
        task.setBatchId(batchId);
        task.setRowId(row.getRowId());
        task.setIndicatorGroupId(group.id);
        task.setIndicatorGroupName(group.name);
        task.setName(group.name);
        task.setSchemaVersion(row.getSchemaVersion() != null ? row.getSchemaVersion() : wideTable.getSchemaVersion());
        task.setExecutionMode("trial");
        task.setIndicatorKeysJson(writeJson(group.indicatorColumns));
        task.setDimensionValuesJson(writeJson(dimensions));
        task.setBusinessDate(businessDate);
        task.setStatus("pending");
        task.setCanRerun(true);
        task.setPlanVersion(row.getPlanVersion() != null ? row.getPlanVersion() : 1);
        task.setRowBindingKey(row.getRowBindingKey() != null ? row.getRowBindingKey() : taskPlanDomainService.buildRowBindingKey(businessDate, dimensions));
        fetchTasks.add(task);
      }
    }

    taskGroupRepository.upsertBatch(taskGroups);
    fetchTaskRepository.upsertBatch(fetchTasks);

    Map<String, Object> out = new LinkedHashMap<String, Object>();
    out.put("batch", buildBatch(batchId, wideTable));
    out.put("task_groups", toTaskGroupDtos(taskGroups));
    out.put("fetch_tasks", toFetchTaskDtos(fetchTasks));
    out.put("row_count", rows.size());
    out.put("task_count", fetchTasks.size());
    return out;
  }

  private List<WideTableRow> filterPersistedRows(
      List<WideTableRow> rows,
      List<String> businessDates,
      Map<String, List<String>> selectedDimensions,
      int maxRows) {
    List<WideTableRow> latestRows = latestPlanRows(rows);
    List<WideTableRow> out = new ArrayList<WideTableRow>();
    boolean requireDate = businessDates != null && !businessDates.isEmpty() && !"snapshot".equals(businessDates.get(0));
    for (WideTableRow row : latestRows) {
      if (row == null) continue;
      if (requireDate && !businessDates.contains(row.getBusinessDate())) {
        continue;
      }
      Map<String, String> dimensions = parseStringMap(row.getDimensionValuesJson());
      boolean matches = true;
      for (Map.Entry<String, List<String>> entry : selectedDimensions.entrySet()) {
        List<String> allowed = entry.getValue();
        if (allowed != null && !allowed.isEmpty() && !allowed.contains(dimensions.get(entry.getKey()))) {
          matches = false;
          break;
        }
      }
      if (!matches) {
        continue;
      }
      out.add(row);
      if (out.size() >= maxRows) {
        break;
      }
    }
    return out;
  }

  private List<WideTableRow> latestPlanRows(List<WideTableRow> rows) {
    List<WideTableRow> out = new ArrayList<WideTableRow>();
    if (rows == null || rows.isEmpty()) {
      return out;
    }
    int latest = 1;
    for (WideTableRow row : rows) {
      if (row != null && row.getPlanVersion() != null && row.getPlanVersion().intValue() > latest) {
        latest = row.getPlanVersion().intValue();
      }
    }
    for (WideTableRow row : rows) {
      if (row != null && (row.getPlanVersion() == null || row.getPlanVersion().intValue() == latest)) {
        out.add(row);
      }
    }
    return out;
  }

  private int resolvePlanVersion(List<WideTableRow> rows) {
    int latest = 1;
    if (rows == null) return latest;
    for (WideTableRow row : rows) {
      if (row != null && row.getPlanVersion() != null && row.getPlanVersion().intValue() > latest) {
        latest = row.getPlanVersion().intValue();
      }
    }
    return latest;
  }

  private List<DimensionRange> buildDimensions(WideTable wideTable, Map<String, List<String>> selectedDimensions) {
    Map<String, Object> scope = parseMap(wideTable.getScopeJson());
    List<Object> rawDimensions = asList(scope.get("dimensions"));
    List<DimensionRange> out = new ArrayList<DimensionRange>();
    for (Object item : rawDimensions) {
      Map<String, Object> raw = asMap(item);
      String key = asString(raw.get("column_key"));
      if (key == null || key.trim().length() == 0) {
        continue;
      }
      List<String> values = selectedDimensions.get(key);
      if (values == null || values.isEmpty()) {
        values = stringList(raw.get("values"));
      }
      if (!values.isEmpty()) {
        out.add(new DimensionRange(key, values));
      }
    }
    return out;
  }

  private List<IndicatorGroup> parseIndicatorGroups(WideTable wideTable) {
    List<Map<String, Object>> rawGroups = parseListMap(wideTable.getIndicatorGroupsJson());
    List<String> fallbackIndicators = schemaIndicatorKeys(wideTable);
    List<IndicatorGroup> out = new ArrayList<IndicatorGroup>();
    for (Map<String, Object> raw : rawGroups) {
      IndicatorGroup group = new IndicatorGroup();
      group.id = asString(raw.get("id"));
      group.name = asString(raw.get("name"));
      group.indicatorColumns = stringList(raw.get("indicator_keys"));
      if (group.indicatorColumns.isEmpty()) {
        group.indicatorColumns = stringList(raw.get("indicator_columns"));
      }
      if (group.indicatorColumns.isEmpty()) {
        group.indicatorColumns = fallbackIndicators;
      }
      if (group.id != null && group.id.trim().length() > 0 && !group.indicatorColumns.isEmpty()) {
        out.add(group);
      }
    }
    if (out.isEmpty() && !fallbackIndicators.isEmpty()) {
      IndicatorGroup fallback = new IndicatorGroup();
      fallback.id = "ig_default_" + wideTable.getId();
      fallback.name = "default";
      fallback.indicatorColumns = fallbackIndicators;
      out.add(fallback);
    }
    return out;
  }

  private List<String> schemaIndicatorKeys(WideTable wideTable) {
    Map<String, Object> schema = parseMap(wideTable.getSchemaJson());
    List<String> keys = new ArrayList<String>();
    for (Object item : asList(schema.get("indicator_columns"))) {
      Map<String, Object> raw = asMap(item);
      String key = asString(raw.get("key"));
      if (key != null && key.trim().length() > 0) {
        keys.add(key);
      }
    }
    return keys;
  }

  private Map<String, Object> buildBatch(String batchId, WideTable wideTable) {
    Map<String, Object> batch = new LinkedHashMap<String, Object>();
    batch.put("id", batchId);
    batch.put("wide_table_id", wideTable.getId());
    batch.put("snapshot_at", Instant.now().toString());
    batch.put("snapshot_label", "trial");
    batch.put("coverage_mode", wideTable.getCollectionCoverageMode() != null ? wideTable.getCollectionCoverageMode() : "incremental_by_business_date");
    batch.put("semantic_time_axis", wideTable.getSemanticTimeAxis() != null ? wideTable.getSemanticTimeAxis() : "business_date");
    batch.put("status", "pending");
    batch.put("is_current", false);
    batch.put("plan_version", 1);
    batch.put("triggered_by", "trial");
    return batch;
  }

  private List<Map<String, Object>> toTaskGroupDtos(List<TaskGroup> taskGroups) {
    List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
    for (TaskGroup taskGroup : taskGroups) {
      Map<String, Object> row = new LinkedHashMap<String, Object>();
      row.put("id", taskGroup.getId());
      row.put("wide_table_id", taskGroup.getWideTableId());
      row.put("batch_id", taskGroup.getBatchId());
      row.put("business_date", taskGroup.getBusinessDate());
      row.put("business_date_label", taskGroup.getBusinessDate());
      row.put("partition_type", taskGroup.getPartitionType());
      row.put("partition_key", taskGroup.getPartitionKey());
      row.put("partition_label", taskGroup.getPartitionLabel());
      row.put("plan_version", taskGroup.getPlanVersion());
      row.put("group_kind", taskGroup.getGroupKind());
      row.put("coverage_status", "current");
      row.put("status", taskGroup.getStatus());
      row.put("total_tasks", taskGroup.getTotalTasks());
      row.put("completed_tasks", taskGroup.getCompletedTasks());
      row.put("failed_tasks", taskGroup.getFailedTasks());
      row.put("triggered_by", taskGroup.getTriggeredBy());
      row.put("created_at", Instant.now().toString());
      row.put("updated_at", Instant.now().toString());
      out.add(row);
    }
    return out;
  }

  private List<Map<String, Object>> toFetchTaskDtos(List<FetchTask> fetchTasks) {
    List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
    for (FetchTask task : fetchTasks) {
      Map<String, Object> row = new LinkedHashMap<String, Object>();
      row.put("id", task.getId());
      row.put("task_group_id", task.getTaskGroupId());
      row.put("wide_table_id", task.getWideTableId());
      row.put("batch_id", task.getBatchId());
      row.put("row_id", task.getRowId());
      row.put("plan_version", task.getPlanVersion());
      row.put("row_binding_key", task.getRowBindingKey());
      row.put("indicator_group_id", task.getIndicatorGroupId());
      row.put("indicator_group_name", task.getIndicatorGroupName());
      row.put("name", task.getName());
      row.put("status", task.getStatus());
      row.put("execution_records", Collections.emptyList());
      row.put("created_at", Instant.now().toString());
      row.put("updated_at", Instant.now().toString());
      out.add(row);
    }
    return out;
  }

  private Map<String, List<String>> selectedDimensionValues(Map<String, Object> body) {
    Object raw = body != null ? body.get("dimensionValues") : null;
    if (raw == null && body != null) {
      raw = body.get("dimension_values");
    }
    Map<String, List<String>> result = new LinkedHashMap<String, List<String>>();
    if (!(raw instanceof Map)) {
      return result;
    }
    for (Map.Entry<?, ?> entry : ((Map<?, ?>) raw).entrySet()) {
      if (entry.getKey() != null) {
        result.put(String.valueOf(entry.getKey()), stringList(entry.getValue()));
      }
    }
    return result;
  }

  private Map<String, Object> parseMap(String json) {
    if (json == null || json.trim().length() == 0) {
      return new LinkedHashMap<String, Object>();
    }
    try {
      return objectMapper.readValue(json, MAP_TYPE);
    } catch (Exception ignored) {
      return new LinkedHashMap<String, Object>();
    }
  }

  private Map<String, String> parseStringMap(String json) {
    Map<String, String> out = new LinkedHashMap<String, String>();
    Map<String, Object> raw = parseMap(json);
    for (Map.Entry<String, Object> entry : raw.entrySet()) {
      out.put(entry.getKey(), entry.getValue() == null ? "" : String.valueOf(entry.getValue()));
    }
    return out;
  }

  private List<Map<String, Object>> parseListMap(String json) {
    if (json == null || json.trim().length() == 0) {
      return Collections.emptyList();
    }
    try {
      return objectMapper.readValue(json, LIST_MAP_TYPE);
    } catch (Exception ignored) {
      return Collections.emptyList();
    }
  }

  private Map<String, Object> asMap(Object value) {
    if (value instanceof Map) {
      return (Map<String, Object>) value;
    }
    return new LinkedHashMap<String, Object>();
  }

  private List<Object> asList(Object value) {
    if (value instanceof List) {
      return (List<Object>) value;
    }
    return Collections.emptyList();
  }

  private List<String> stringList(Object value) {
    if (!(value instanceof List)) {
      return Collections.emptyList();
    }
    List<String> out = new ArrayList<String>();
    for (Object item : (List<?>) value) {
      if (item != null && String.valueOf(item).trim().length() > 0) {
        out.add(String.valueOf(item));
      }
    }
    return out;
  }

  private String writeJson(Object value) {
    try {
      return objectMapper.writeValueAsString(value);
    } catch (Exception ignored) {
      return null;
    }
  }

  private int asInt(Object value, int fallback) {
    if (value instanceof Number) {
      return ((Number) value).intValue();
    }
    try {
      return value == null ? fallback : Integer.parseInt(String.valueOf(value));
    } catch (Exception ignored) {
      return fallback;
    }
  }

  private String asString(Object value) {
    return value == null ? null : String.valueOf(value);
  }

  private String sanitize(String value) {
    if (value == null || value.trim().length() == 0) {
      return "snapshot";
    }
    return value.replaceAll("[^a-zA-Z0-9]", "");
  }
}
