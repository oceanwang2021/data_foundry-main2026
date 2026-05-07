package com.huatai.datafoundry.backend.requirement.application.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.huatai.datafoundry.backend.requirement.application.command.RequirementCreateCommand;
import com.huatai.datafoundry.backend.requirement.application.command.RequirementUpdateCommand;
import com.huatai.datafoundry.backend.requirement.application.command.WideTableCreateCommand;
import com.huatai.datafoundry.backend.requirement.application.command.WideTableUpdateCommand;
import com.huatai.datafoundry.backend.requirement.application.event.RequirementSubmittedEvent;
import com.huatai.datafoundry.backend.requirement.domain.model.Requirement;
import com.huatai.datafoundry.backend.requirement.domain.model.WideTable;
import com.huatai.datafoundry.backend.requirement.domain.model.WideTableRow;
import com.huatai.datafoundry.backend.requirement.domain.repository.RequirementRepository;
import com.huatai.datafoundry.backend.requirement.domain.repository.WideTableRowRepository;
import com.huatai.datafoundry.backend.task.application.service.PromptRenderService;
import com.huatai.datafoundry.backend.task.application.service.TaskPlanAppService;
import java.util.ArrayList;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class RequirementAppService {
  private final RequirementRepository requirementRepository;
  private final ObjectMapper objectMapper;
  private final ApplicationEventPublisher eventPublisher;
  private final TaskPlanAppService taskPlanAppService;
  private final PromptRenderService promptRenderService;
  private final WideTableRowRepository wideTableRowRepository;

  public RequirementAppService(
      RequirementRepository requirementRepository,
      ObjectMapper objectMapper,
      ApplicationEventPublisher eventPublisher,
      TaskPlanAppService taskPlanAppService,
      PromptRenderService promptRenderService,
      WideTableRowRepository wideTableRowRepository) {
    this.requirementRepository = requirementRepository;
    this.objectMapper = objectMapper;
    this.eventPublisher = eventPublisher;
    this.taskPlanAppService = taskPlanAppService;
    this.promptRenderService = promptRenderService;
    this.wideTableRowRepository = wideTableRowRepository;
  }

  @Transactional
  public void createRequirement(
      String projectId, String requirementId, String wideTableId, RequirementCreateCommand command) {
    if (command == null || command.getTitle() == null || command.getTitle().trim().isEmpty()) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Requirement title is required");
    }

    Requirement record = new Requirement();
    record.setId(requirementId);
    record.setProjectId(projectId);
    record.setTitle(command.getTitle().trim());
    record.setPhase(command.getPhase() != null ? command.getPhase() : "production");
    record.setStatus("draft");
    record.setSchemaLocked(Boolean.FALSE);
    record.setOwner(command.getOwner());
    record.setAssignee(command.getAssignee());
    record.setBusinessGoal(command.getBusinessGoal());
    record.setBackgroundKnowledge(command.getBackgroundKnowledge());
    record.setDeliveryScope(command.getDeliveryScope());
    record.setDataUpdateEnabled(command.getDataUpdateEnabled());
    record.setDataUpdateMode(command.getDataUpdateMode());
    record.setCollectionPolicyJson(writeJson(command.getCollectionPolicy()));

    WideTable wideTableBase = toWideTableBase(command.getWideTable());
    WideTable primaryWideTable =
        buildPrimaryWideTableRecord(requirementId, record.getTitle(), wideTableId, wideTableBase);
    ensurePrimaryWideTableDefaults(primaryWideTable);

    requirementRepository.insertRequirement(record);
    requirementRepository.insertWideTable(primaryWideTable);
  }

  @Transactional
  public void updateByProjectAndId(
      String projectId, String requirementId, RequirementUpdateCommand command) {
    Requirement existing = requirementRepository.getByProjectAndId(projectId, requirementId);
    if (existing == null) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Requirement not found");
    }
    // Submit semantics: moving to "ready" makes the requirement executable.
    // Definition edits remain allowed; downstream plans are versioned/invalidated by the frontend workflow.
    Requirement toUpdate = new Requirement();
    toUpdate.setId(requirementId);
    toUpdate.setProjectId(projectId);
    if (command != null) {
      toUpdate.setTitle(command.getTitle());
      toUpdate.setStatus(command.getStatus());
      toUpdate.setOwner(command.getOwner());
      toUpdate.setAssignee(command.getAssignee());
      toUpdate.setBusinessGoal(command.getBusinessGoal());
      toUpdate.setBackgroundKnowledge(command.getBackgroundKnowledge());
      toUpdate.setDeliveryScope(command.getDeliveryScope());
      toUpdate.setDataUpdateEnabled(command.getDataUpdateEnabled());
      toUpdate.setDataUpdateMode(command.getDataUpdateMode());
      if (command.getProcessingRuleDrafts() != null) {
        toUpdate.setProcessingRuleDraftsJson(writeJson(command.getProcessingRuleDrafts()));
      }
      toUpdate.setSchemaLocked(Boolean.FALSE);
    }
    int updated = requirementRepository.updateRequirementByProjectAndId(toUpdate);
    if (updated <= 0) {
      throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Failed to update requirement");
    }

    if (command != null && "ready".equalsIgnoreCase(command.getStatus())) {
      // Publish AFTER_COMMIT event (handled by RequirementSubmittedHandler).
      eventPublisher.publishEvent(new RequirementSubmittedEvent(requirementId));
    }
  }

  @Transactional
  public void updateWideTableForRequirement(
      String requirementId, String wideTableId, WideTableUpdateCommand command) {
    Requirement requirement = requirementRepository.getById(requirementId);
    if (requirement == null) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Requirement not found");
    }
    WideTable existing = requirementRepository.getWideTableByIdForRequirement(requirementId, wideTableId);
    if (existing == null) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Wide table not found");
    }

    WideTable toUpdate = new WideTable();
    toUpdate.setId(existing.getId());
    toUpdate.setRequirementId(existing.getRequirementId());
    if (command != null) {
      toUpdate.setTitle(command.getTitle());
      toUpdate.setDescription(command.getDescription());
      toUpdate.setSemanticTimeAxis(command.getSemanticTimeAxis());
      toUpdate.setCollectionCoverageMode(command.getCollectionCoverageMode());

      toUpdate.setSchemaJson(writeJson(command.getSchema()));
      toUpdate.setScopeJson(writeJson(command.getScope()));
      toUpdate.setIndicatorGroupsJson(writeJson(command.getIndicatorGroups()));
      toUpdate.setScheduleRulesJson(writeJson(command.getScheduleRules()));

      Integer schemaVersion = command.inferSchemaVersion();
      if (schemaVersion != null) {
        toUpdate.setSchemaVersion(schemaVersion);
      }
    }

    int updated = requirementRepository.updateWideTableByIdAndRequirement(toUpdate);
    if (updated <= 0) {
      throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Failed to update wide table");
    }
  }

  public String writeJson(Object value) {
    if (value == null) return null;
    try {
      return objectMapper.writeValueAsString(value);
    } catch (Exception ex) {
      return null;
    }
  }

  public static String buildRequirementId() {
    int year = LocalDate.now().getYear();
    String token = UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase();
    return String.format("REQ-%d-%s", year, token);
  }

  public static WideTable buildPrimaryWideTableRecord(
      String requirementId, String requirementTitle, String wideTableId, WideTable base) {
    WideTable record = new WideTable();
    record.setId(wideTableId);
    record.setSortOrder(0);
    record.setRequirementId(requirementId);
    record.setTitle(requirementTitle != null ? requirementTitle : "宽表");
    record.setDescription(base != null ? base.getDescription() : null);
    record.setTableName(base != null && base.getTableName() != null ? base.getTableName() : "wide_table_" + requirementId);
    record.setSchemaVersion(base != null && base.getSchemaVersion() != null ? base.getSchemaVersion() : 1);
    record.setSchemaJson(base != null ? base.getSchemaJson() : null);
    record.setScopeJson(base != null ? base.getScopeJson() : null);
    record.setIndicatorGroupsJson(base != null ? base.getIndicatorGroupsJson() : "[]");
    record.setScheduleRulesJson(base != null ? base.getScheduleRulesJson() : "[]");
    record.setSemanticTimeAxis(base != null ? base.getSemanticTimeAxis() : null);
    record.setCollectionCoverageMode(base != null ? base.getCollectionCoverageMode() : null);
    record.setStatus(base != null && base.getStatus() != null ? base.getStatus() : "active");
    record.setRecordCount(base != null && base.getRecordCount() != null ? base.getRecordCount() : 0);
    return record;
  }

  private WideTable toWideTableBase(WideTableCreateCommand command) {
    if (command == null) {
      return null;
    }
    WideTable base = new WideTable();
    base.setTitle(command.getTitle());
    base.setDescription(command.getDescription());
    base.setTableName(command.getTableName());
    base.setSchemaVersion(command.getSchemaVersion());
    base.setSemanticTimeAxis(command.getSemanticTimeAxis());
    base.setCollectionCoverageMode(command.getCollectionCoverageMode());
    base.setStatus(command.getStatus());

    base.setSchemaJson(writeJson(command.getSchema()));
    base.setScopeJson(writeJson(command.getScope()));
    base.setIndicatorGroupsJson(writeJson(command.getIndicatorGroups()));
    base.setScheduleRulesJson(writeJson(command.getScheduleRules()));
    return base;
  }

  private void ensurePrimaryWideTableDefaults(WideTable record) {
    if (record == null) return;
    if (record.getIndicatorGroupsJson() == null) {
      record.setIndicatorGroupsJson("[]");
    }
    if (record.getScheduleRulesJson() == null) {
      record.setScheduleRulesJson("[]");
    }
  }

  @Transactional
  public Map<String, Object> persistWideTablePreview(
      String requirementId, String wideTableId, Map<String, Object> body) {
    assertWideTableExists(requirementId, wideTableId);
    int rowCount = persistWideTableSnapshot(requirementId, wideTableId, body);
    Map<String, Object> out = new HashMap<String, Object>();
    out.put("ok", true);
    out.put("row_count", rowCount);
    return out;
  }

  public Map<String, Object> previewIndicatorGroupPrompt(
      String requirementId, String wideTableId, String groupId, Map<String, Object> body) {
    Requirement requirement = requirementRepository.getById(requirementId);
    if (requirement == null) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Requirement not found");
    }
    WideTable wideTable = requirementRepository.getWideTableByIdForRequirement(requirementId, wideTableId);
    if (wideTable == null) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Wide table not found");
    }

    Map<String, Object> indicatorGroup = findIndicatorGroup(wideTable.getIndicatorGroupsJson(), groupId);
    if (indicatorGroup == null || indicatorGroup.isEmpty()) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Indicator group not found");
    }

    Map<String, String> dimensionValues = new LinkedHashMap<String, String>();
    if (body != null) {
      Object rawValues = body.get("dimension_values");
      if (rawValues instanceof Map) {
        for (Map.Entry<?, ?> entry : ((Map<?, ?>) rawValues).entrySet()) {
          if (entry.getKey() != null) {
            dimensionValues.put(
                String.valueOf(entry.getKey()),
                entry.getValue() == null ? "" : String.valueOf(entry.getValue()));
          }
        }
      }
    }
    String businessDate = body != null && body.get("business_date") != null
        ? String.valueOf(body.get("business_date"))
        : null;

    PromptRenderService.PromptRenderResult result =
        promptRenderService.render(requirement, wideTable, indicatorGroup, dimensionValues, businessDate);
    Map<String, Object> out = new LinkedHashMap<String, Object>();
    out.put("query", result.getQuery());
    out.put("background", result.getBackground());
    out.put("rendered_prompt", result.getRenderedPrompt());
    out.put("prompt_template", result.getPromptTemplate());
    out.put("variables", result.getPromptVariables());
    out.put("placeholder_schema", promptRenderService.resolvePlaceholderSchema(requirement, wideTable, indicatorGroup));
    return out;
  }

  @Transactional
  public Map<String, Object> persistWideTablePlan(
      String requirementId, String wideTableId, Map<String, Object> body) {
    assertWideTableExists(requirementId, wideTableId);
    int rowCount = persistWideTableSnapshot(requirementId, wideTableId, body);
    boolean invalidateMissing = false;
    if (body != null) {
      Object flag = body.get("invalidate_missing");
      invalidateMissing = isTruthy(flag);
    }
    if (body != null) {
      Object taskGroupsObj = body.get("task_groups");
      if (taskGroupsObj instanceof List) {
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> taskGroups = (List<Map<String, Object>>) taskGroupsObj;
        taskPlanAppService.persistPlanTaskGroups(requirementId, wideTableId, taskGroups, invalidateMissing);
      }
    }
    Map<String, Object> out = new HashMap<String, Object>();
    out.put("ok", true);
    out.put("row_count", rowCount);
    return out;
  }

  private int persistWideTableSnapshot(String requirementId, String wideTableId, Map<String, Object> body) {
    if (body == null) {
      return 0;
    }
    WideTable toUpdate = new WideTable();
    toUpdate.setId(wideTableId);
    toUpdate.setRequirementId(requirementId);
    if (body.get("schema") != null) {
      toUpdate.setSchemaJson(writeJson(body.get("schema")));
    }
    if (body.get("scope") != null) {
      toUpdate.setScopeJson(writeJson(body.get("scope")));
    }
    if (body.get("indicator_groups") != null) {
      toUpdate.setIndicatorGroupsJson(writeJson(body.get("indicator_groups")));
    }
    if (body.get("schedule_rules") != null) {
      toUpdate.setScheduleRulesJson(writeJson(body.get("schedule_rules")));
    }
    if (body.get("semantic_time_axis") != null) {
      toUpdate.setSemanticTimeAxis(String.valueOf(body.get("semantic_time_axis")));
    }
    if (body.get("collection_coverage_mode") != null) {
      toUpdate.setCollectionCoverageMode(String.valueOf(body.get("collection_coverage_mode")));
    }
    if (body.get("status") != null) {
      toUpdate.setStatus(String.valueOf(body.get("status")));
    }
    Integer recordCount = asInteger(body.get("record_count"));
    Object rowsObj = body.get("rows");
    if (recordCount == null && rowsObj instanceof List) {
      recordCount = Integer.valueOf(((List<?>) rowsObj).size());
    }
    if (recordCount != null) {
      toUpdate.setRecordCount(recordCount);
    }
    Integer schemaVersion = inferSchemaVersion(body.get("schema"));
    if (schemaVersion != null) {
      toUpdate.setSchemaVersion(schemaVersion);
    }

    int updated = requirementRepository.updateWideTableByIdAndRequirement(toUpdate);
    if (updated <= 0) {
      throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Failed to update wide table snapshot");
    }

    if (!(rowsObj instanceof List)) {
      return 0;
    }
    @SuppressWarnings("unchecked")
    List<Object> rawRows = (List<Object>) rowsObj;
    List<WideTableRow> rows = new ArrayList<WideTableRow>();
    int sortOrder = 0;
    for (Object item : rawRows) {
      if (!(item instanceof Map)) continue;
      @SuppressWarnings("unchecked")
      Map<String, Object> raw = (Map<String, Object>) item;
      Integer rowId = asInteger(raw.get("row_id"));
      if (rowId == null) {
        continue;
      }
      WideTableRow row = new WideTableRow();
      row.setWideTableId(wideTableId);
      row.setRowId(rowId);
      row.setSortOrder(Integer.valueOf(sortOrder++));
      row.setRequirementId(requirementId);
      row.setSchemaVersion(schemaVersion != null ? schemaVersion : Integer.valueOf(1));
      row.setPlanVersion(asIntegerOr(raw.get("plan_version"), 1));
      row.setRowStatus(asStringOr(raw.get("row_status"), "initialized"));
      row.setDimensionValuesJson(writeJson(raw.get("dimension_values")));
      row.setBusinessDate(asString(raw.get("business_date")));
      row.setRowBindingKey(asString(raw.get("row_binding_key")));
      row.setIndicatorValuesJson(writeJson(raw.get("indicator_values")));
      row.setSystemValuesJson(writeJson(raw.get("system_values")));
      rows.add(row);
    }
    if (rows.isEmpty()) {
      return 0;
    }
    wideTableRowRepository.upsertBatch(rows);
    return rows.size();
  }

  private boolean isTruthy(Object value) {
    if (value instanceof Boolean) {
      return ((Boolean) value).booleanValue();
    }
    if (value instanceof Number) {
      return ((Number) value).intValue() != 0;
    }
    if (value == null) {
      return false;
    }
    String s = String.valueOf(value).trim();
    return "true".equalsIgnoreCase(s) || "1".equals(s) || "yes".equalsIgnoreCase(s);
  }

  private Integer inferSchemaVersion(Object schemaObj) {
    if (!(schemaObj instanceof Map)) {
      return null;
    }
    Object version = ((Map<?, ?>) schemaObj).get("version");
    return asInteger(version);
  }

  private static Integer asInteger(Object value) {
    if (value instanceof Number) {
      return Integer.valueOf(((Number) value).intValue());
    }
    if (value == null) {
      return null;
    }
    try {
      return Integer.valueOf(Integer.parseInt(String.valueOf(value)));
    } catch (Exception ex) {
      return null;
    }
  }

  private static Integer asIntegerOr(Object value, int fallback) {
    Integer parsed = asInteger(value);
    return parsed != null ? parsed : Integer.valueOf(fallback);
  }

  private static String asString(Object value) {
    return value == null ? null : String.valueOf(value);
  }

  private static String asStringOr(Object value, String fallback) {
    String s = asString(value);
    return (s == null || s.trim().isEmpty()) ? fallback : s;
  }

  public void assertWideTableExists(String requirementId, String wideTableId) {
    Requirement requirement = requirementRepository.getById(requirementId);
    if (requirement == null) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Requirement not found");
    }
    WideTable wideTable = requirementRepository.getWideTableByIdForRequirement(requirementId, wideTableId);
    if (wideTable == null) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Wide table not found");
    }
  }

  private Map<String, Object> findIndicatorGroup(String indicatorGroupsJson, String groupId) {
    List<Map<String, Object>> groups = parseListMap(indicatorGroupsJson);
    for (Map<String, Object> group : groups) {
      if (groupId != null && groupId.equals(String.valueOf(group.get("id")))) {
        return group;
      }
    }
    return new LinkedHashMap<String, Object>();
  }

  private List<Map<String, Object>> parseListMap(String json) {
    if (json == null || json.trim().isEmpty()) {
      return new ArrayList<Map<String, Object>>();
    }
    try {
      return objectMapper.readValue(
          json, new com.fasterxml.jackson.core.type.TypeReference<List<Map<String, Object>>>() {});
    } catch (Exception ex) {
      return new ArrayList<Map<String, Object>>();
    }
  }
}
