package com.huatai.datafoundry.backend.task.application.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.huatai.datafoundry.backend.requirement.domain.model.Requirement;
import com.huatai.datafoundry.backend.requirement.domain.model.WideTable;
import com.huatai.datafoundry.backend.requirement.domain.repository.RequirementRepository;
import com.huatai.datafoundry.backend.task.domain.model.FetchTask;
import com.huatai.datafoundry.backend.task.domain.model.TaskGroup;
import com.huatai.datafoundry.backend.task.domain.repository.FetchTaskRepository;
import com.huatai.datafoundry.backend.task.domain.repository.TaskGroupRepository;
import com.huatai.datafoundry.contract.agent.AgentExecutionRequest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AgentExecutionRequestAppService {
  private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<Map<String, Object>>() {};
  private static final TypeReference<List<Map<String, Object>>> LIST_MAP_TYPE =
      new TypeReference<List<Map<String, Object>>>() {};

  private final FetchTaskRepository fetchTaskRepository;
  private final TaskGroupRepository taskGroupRepository;
  private final RequirementRepository requirementRepository;
  private final PromptRenderService promptRenderService;
  private final ObjectMapper objectMapper;

  public AgentExecutionRequestAppService(
      FetchTaskRepository fetchTaskRepository,
      TaskGroupRepository taskGroupRepository,
      RequirementRepository requirementRepository,
      PromptRenderService promptRenderService,
      ObjectMapper objectMapper) {
    this.fetchTaskRepository = fetchTaskRepository;
    this.taskGroupRepository = taskGroupRepository;
    this.requirementRepository = requirementRepository;
    this.promptRenderService = promptRenderService;
    this.objectMapper = objectMapper;
  }

  public AgentExecutionRequest buildForTask(String taskId) {
    FetchTask task = fetchTaskRepository.getById(taskId);
    if (task == null) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Task not found");
    }
    return buildForTask(task);
  }

  public List<AgentExecutionRequest> buildForTaskGroup(String taskGroupId) {
    TaskGroup taskGroup = taskGroupRepository.getById(taskGroupId);
    if (taskGroup == null) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "TaskGroup not found");
    }
    List<FetchTask> tasks = fetchTaskRepository.listByTaskGroup(taskGroupId);
    if (tasks == null || tasks.isEmpty()) {
      return Collections.emptyList();
    }
    List<AgentExecutionRequest> requests = new ArrayList<AgentExecutionRequest>(tasks.size());
    for (FetchTask task : tasks) {
      requests.add(buildForTask(task));
    }
    return requests;
  }

  private AgentExecutionRequest buildForTask(FetchTask task) {
    Requirement requirement = requirementRepository.getById(task.getRequirementId());
    if (requirement == null) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Requirement not found");
    }
    WideTable wideTable =
        requirementRepository.getWideTableByIdForRequirement(task.getRequirementId(), task.getWideTableId());
    if (wideTable == null) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Wide table not found");
    }

    Map<String, Object> schema = parseMap(wideTable.getSchemaJson());
    Map<String, Object> indicatorGroup = findIndicatorGroup(wideTable.getIndicatorGroupsJson(), task.getIndicatorGroupId());
    Map<String, String> dimensionValues = parseStringMap(task.getDimensionValuesJson());
    PromptRenderService.PromptRenderResult rendered =
        promptRenderService.render(requirement, wideTable, indicatorGroup, dimensionValues, task.getBusinessDate());
    Map<String, Object> collectionPolicy = parseMap(requirement.getCollectionPolicyJson());

    AgentExecutionRequest request = new AgentExecutionRequest();
    request.setTaskId(task.getId());
    request.setRequirementId(task.getRequirementId());
    request.setWideTableId(task.getWideTableId());
    request.setTaskGroupId(task.getTaskGroupId());
    request.setBatchId(task.getBatchId());
    request.setRowId(task.getRowId());
    request.setBusinessDate(task.getBusinessDate());
    request.setCollectionCoverageMode(wideTable.getCollectionCoverageMode());
    request.setDimensionValues(dimensionValues);
    request.setIndicatorKeys(parseStringList(task.getIndicatorKeysJson()));
    request.setIndicatorNames(buildIndicatorMetaMap(schema, request.getIndicatorKeys(), "name"));
    request.setIndicatorDescriptions(buildIndicatorMetaMap(schema, request.getIndicatorKeys(), "description"));
    request.setIndicatorUnits(buildIndicatorMetaMap(schema, request.getIndicatorKeys(), "unit"));
    request.setSearchEngines(stringList(collectionPolicy.get("search_engines")));
    request.setPreferredSites(stringList(collectionPolicy.get("preferred_sites")));
    request.setSitePolicy(asString(collectionPolicy.get("site_policy")));
    request.setKnowledgeBases(stringList(collectionPolicy.get("knowledge_bases")));
    request.setFixedUrls(stringList(collectionPolicy.get("fixed_urls")));
    request.setQuery(rendered.getQuery());
    request.setBackground(rendered.getBackground());
    request.setRenderedPrompt(rendered.getRenderedPrompt());
    request.setPromptTemplate(rendered.getPromptTemplate());
    request.setPromptVariables(rendered.getPromptVariables());
    request.setExecutionMode(task.getExecutionMode());
    request.setDefaultAgent(asString(indicatorGroup.get("default_agent")));
    return request;
  }

  private Map<String, Object> findIndicatorGroup(String indicatorGroupsJson, String indicatorGroupId) {
    List<Map<String, Object>> groups = parseListMap(indicatorGroupsJson);
    for (Map<String, Object> group : groups) {
      if (indicatorGroupId != null && indicatorGroupId.equals(asString(group.get("id")))) {
        return group;
      }
    }
    return groups.isEmpty() ? new LinkedHashMap<String, Object>() : groups.get(0);
  }

  private Map<String, String> buildIndicatorMetaMap(
      Map<String, Object> schema, List<String> indicatorKeys, String field) {
    Map<String, String> result = new LinkedHashMap<String, String>();
    List<Object> columns = asList(schema.get("indicator_columns"));
    for (Object item : columns) {
      Map<String, Object> column = convertMap(item);
      String key = asString(column.get("key"));
      if (key == null || (indicatorKeys != null && !indicatorKeys.contains(key))) {
        continue;
      }
      String value = asString(column.get(field));
      result.put(key, value != null ? value : key);
    }
    return result;
  }

  private Map<String, String> parseStringMap(String json) {
    Map<String, Object> raw = parseMap(json);
    Map<String, String> result = new LinkedHashMap<String, String>();
    for (Map.Entry<String, Object> entry : raw.entrySet()) {
      result.put(entry.getKey(), entry.getValue() == null ? "" : String.valueOf(entry.getValue()));
    }
    return result;
  }

  private List<String> parseStringList(String json) {
    if (json == null || json.trim().length() == 0) {
      return Collections.emptyList();
    }
    try {
      List<Object> items = objectMapper.readValue(json, new TypeReference<List<Object>>() {});
      return stringList(items);
    } catch (Exception ignored) {
      return Collections.emptyList();
    }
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

  private Map<String, Object> convertMap(Object value) {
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
    List<String> result = new ArrayList<String>();
    for (Object item : (List<?>) value) {
      if (item != null) {
        result.add(String.valueOf(item));
      }
    }
    return result;
  }

  private String asString(Object value) {
    return value == null ? null : String.valueOf(value);
  }
}
