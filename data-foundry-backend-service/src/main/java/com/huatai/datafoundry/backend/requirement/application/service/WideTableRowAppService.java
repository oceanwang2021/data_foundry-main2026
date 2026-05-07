package com.huatai.datafoundry.backend.requirement.application.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.huatai.datafoundry.backend.requirement.domain.model.WideTableRow;
import com.huatai.datafoundry.backend.requirement.domain.repository.WideTableRowRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class WideTableRowAppService {
  private final WideTableRowRepository wideTableRowRepository;
  private final ObjectMapper objectMapper;

  public WideTableRowAppService(
      WideTableRowRepository wideTableRowRepository,
      ObjectMapper objectMapper) {
    this.wideTableRowRepository = wideTableRowRepository;
    this.objectMapper = objectMapper;
  }

  public List<Map<String, Object>> listByWideTable(String wideTableId) {
    return toResponseList(wideTableRowRepository.listByWideTable(wideTableId));
  }

  public List<Map<String, Object>> listByRequirement(String requirementId) {
    return toResponseList(wideTableRowRepository.listByRequirement(requirementId));
  }

  @Transactional
  public Map<String, Object> updateRow(
      String wideTableId, Integer rowId, Map<String, Object> body) {
    WideTableRow row = wideTableRowRepository.get(wideTableId, rowId);
    if (row == null) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Wide table row not found");
    }

    Map<String, Object> indicatorValues = readObject(row.getIndicatorValuesJson());
    Map<String, Object> systemValues = readObject(row.getSystemValuesJson());
    String rowStatus = row.getRowStatus();

    if (body != null) {
      Object incomingIndicators = body.get("indicator_values");
      if (incomingIndicators instanceof Map) {
        indicatorValues.putAll(toStringKeyMap((Map<?, ?>) incomingIndicators));
      }
      Object incomingSystem = body.get("system_values");
      if (incomingSystem instanceof Map) {
        systemValues.putAll(toStringKeyMap((Map<?, ?>) incomingSystem));
      }
      if (body.get("row_status") != null) {
        rowStatus = String.valueOf(body.get("row_status"));
      }
    }

    wideTableRowRepository.updateValues(
        wideTableId,
        rowId,
        rowStatus != null ? rowStatus : "initialized",
        writeJson(indicatorValues),
        writeJson(systemValues));

    Map<String, Object> out = new LinkedHashMap<String, Object>();
    out.put("ok", true);
    return out;
  }

  @Transactional
  public void mergeAgentIndicators(
      String scheduleJobId,
      String taskId,
      String wideTableId,
      Integer rowId,
      String status,
      List<Map<String, Object>> indicators) {
    mergeAgentCallback(scheduleJobId, taskId, wideTableId, rowId, status, indicators, null);
  }

  @Transactional
  public void mergeAgentCallback(
      String scheduleJobId,
      String taskId,
      String wideTableId,
      Integer rowId,
      String status,
      List<Map<String, Object>> indicators,
      Map<String, Object> agentResponse) {
    if (wideTableId == null || rowId == null) {
      return;
    }
    WideTableRow row = wideTableRowRepository.get(wideTableId, rowId);
    if (row == null) {
      return;
    }

    Map<String, Object> indicatorValues = readObject(row.getIndicatorValuesJson());
    if (indicators != null) {
      for (Map<String, Object> indicator : indicators) {
        if (indicator == null) continue;
        String key = asString(firstNonNull(indicator.get("indicator_key"), indicator.get("indicatorKey")));
        if (key == null || key.trim().isEmpty()) continue;
        Map<String, Object> cell = new LinkedHashMap<String, Object>();
        cell.put("value", firstNonNull(indicator.get("value"), indicator.get("raw_value")));
        cell.put("value_description", firstNonNull(indicator.get("value_description"), indicator.get("valueDescription")));
        cell.put("data_source", firstNonNull(indicator.get("data_source"), indicator.get("dataSource")));
        cell.put("source_url", firstNonNull(indicator.get("source_url"), indicator.get("sourceUrl")));
        cell.put(
            "source_link",
            firstNonNull(indicator.get("source_link"), firstNonNull(indicator.get("sourceLink"), indicator.get("sourceUrl"))));
        cell.put("quote_text", firstNonNull(indicator.get("quote_text"), indicator.get("quoteText")));
        cell.put("confidence", indicator.get("confidence"));
        if (indicator.get("semantic") != null) {
          cell.put("semantic", indicator.get("semantic"));
        }
        indicatorValues.put(key, cell);
      }
    }

    Map<String, Object> systemValues = readObject(row.getSystemValuesJson());
    systemValues.put("last_task_id", taskId);
    systemValues.put("last_schedule_job_id", scheduleJobId);
    systemValues.put("last_callback_status", status);
    systemValues.put("last_agent_callback_at", Instant.now().toString());
    mergeRawAgentResponse(systemValues, agentResponse);

    String nextRowStatus = "completed".equalsIgnoreCase(status) ? "completed" : "failed";
    wideTableRowRepository.updateValues(
        wideTableId,
        rowId,
        nextRowStatus,
        writeJson(indicatorValues),
        writeJson(systemValues));
  }

  private void mergeRawAgentResponse(Map<String, Object> systemValues, Map<String, Object> agentResponse) {
    if (agentResponse == null || agentResponse.isEmpty()) {
      return;
    }
    putIfPresent(systemValues, "agent_external_task_id", firstNonNull(agentResponse.get("external_task_id"), agentResponse.get("externalTaskId")));
    putIfPresent(systemValues, "agent_trace_id", firstNonNull(agentResponse.get("trace_id"), agentResponse.get("traceId")));
    putIfPresent(systemValues, "agent_final_report", firstNonNull(agentResponse.get("final_report"), agentResponse.get("finalReport")));
    putIfPresent(systemValues, "agent_search_results", firstNonNull(agentResponse.get("search_results"), agentResponse.get("searchResults")));
    putIfPresent(systemValues, "agent_raw_result", firstNonNull(agentResponse.get("raw_result"), agentResponse.get("rawResult")));
  }

  private static void putIfPresent(Map<String, Object> target, String key, Object value) {
    if (value != null) {
      target.put(key, value);
    }
  }

  private List<Map<String, Object>> toResponseList(List<WideTableRow> rows) {
    List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
    if (rows == null) return out;
    for (WideTableRow row : rows) {
      if (row != null) {
        out.add(toResponse(row));
      }
    }
    return out;
  }

  private Map<String, Object> toResponse(WideTableRow row) {
    Map<String, Object> out = new LinkedHashMap<String, Object>();
    out.put("wide_table_id", row.getWideTableId());
    out.put("row_id", row.getRowId());
    out.put("sort_order", row.getSortOrder());
    out.put("requirement_id", row.getRequirementId());
    out.put("schema_version", row.getSchemaVersion());
    out.put("plan_version", row.getPlanVersion());
    out.put("row_status", row.getRowStatus());
    out.put("dimension_values", readObject(row.getDimensionValuesJson()));
    out.put("business_date", row.getBusinessDate());
    out.put("row_binding_key", row.getRowBindingKey());
    out.put("indicator_values", readObject(row.getIndicatorValuesJson()));
    out.put("system_values", readObject(row.getSystemValuesJson()));
    out.put("created_at", row.getCreatedAt());
    out.put("updated_at", row.getUpdatedAt());
    return out;
  }

  private Map<String, Object> readObject(String raw) {
    if (raw == null || raw.trim().isEmpty()) {
      return new LinkedHashMap<String, Object>();
    }
    try {
      return objectMapper.readValue(raw, new TypeReference<Map<String, Object>>() {});
    } catch (Exception ex) {
      return new LinkedHashMap<String, Object>();
    }
  }

  private Map<String, Object> toStringKeyMap(Map<?, ?> raw) {
    Map<String, Object> out = new LinkedHashMap<String, Object>();
    if (raw == null) return out;
    for (Map.Entry<?, ?> entry : raw.entrySet()) {
      if (entry.getKey() != null) {
        out.put(String.valueOf(entry.getKey()), entry.getValue());
      }
    }
    return out;
  }

  private String writeJson(Object value) {
    if (value == null) return null;
    try {
      return objectMapper.writeValueAsString(value);
    } catch (Exception ex) {
      return null;
    }
  }

  private static Object firstNonNull(Object first, Object second) {
    return first != null ? first : second;
  }

  private static String asString(Object value) {
    return value == null ? null : String.valueOf(value);
  }
}
