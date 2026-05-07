package com.huatai.datafoundry.backend.task.application.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.huatai.datafoundry.backend.requirement.domain.model.Requirement;
import com.huatai.datafoundry.backend.requirement.domain.model.WideTable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;

@Service
public class PromptRenderService {
  private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<Map<String, Object>>() {};
  private static final TypeReference<List<Object>> LIST_TYPE = new TypeReference<List<Object>>() {};
  private static final Pattern PLACEHOLDER_PATTERN = Pattern.compile("\\{\\{\\s*([a-zA-Z0-9_.-]+)\\s*\\}\\}");

  private final ObjectMapper objectMapper;

  public PromptRenderService(ObjectMapper objectMapper) {
    this.objectMapper = objectMapper;
  }

  public PromptRenderResult render(
      Requirement requirement,
      WideTable wideTable,
      Map<String, Object> indicatorGroup,
      Map<String, String> dimensionValues,
      String businessDate) {
    Map<String, String> variables =
        buildVariables(requirement, wideTable, indicatorGroup, dimensionValues, businessDate);
    Map<String, Object> promptConfig = asMap(indicatorGroup != null ? indicatorGroup.get("prompt_config") : null);

    String queryTemplate = trimToNull(asString(promptConfig.get("query_template")));
    if (queryTemplate == null) {
      queryTemplate = trimToNull(asString(promptConfig.get("core_query_requirement")));
    }
    if (queryTemplate == null) {
      queryTemplate = "{{requirement.title}} {{indicator_group.name}} {{indicator_list}}";
    }

    String backgroundTemplate = trimToNull(asString(promptConfig.get("background_template")));
    if (backgroundTemplate == null) {
      backgroundTemplate = trimToNull(asString(promptConfig.get("business_knowledge")));
    }
    if (backgroundTemplate == null) {
      backgroundTemplate = "{{requirement.background_knowledge}}";
    }

    String query = renderTemplate(queryTemplate, variables);
    String background = renderTemplate(backgroundTemplate, variables);

    Map<String, String> promptVariables = new LinkedHashMap<String, String>(variables);
    promptVariables.put("query", query);
    promptVariables.put("background", background);

    String promptTemplate = trimToNull(asString(indicatorGroup != null ? indicatorGroup.get("prompt_template") : null));
    if (promptTemplate == null) {
      promptTemplate =
          "请围绕以下信息完成AI采集。\n\n查询主题：{{query}}\n\n背景信息：{{background}}\n\n指标组：{{indicator_group.name}}\n指标列表：{{indicator_list}}\n\n当前维度：\n{{dimension_lines}}\n\n请返回结构化结果并保留来源链接。";
    }
    String renderedPrompt = renderTemplate(promptTemplate, promptVariables);

    PromptRenderResult result = new PromptRenderResult();
    result.setQuery(query);
    result.setBackground(background);
    result.setRenderedPrompt(renderedPrompt);
    result.setPromptTemplate(promptTemplate);
    result.setPromptVariables(promptVariables);
    return result;
  }

  public List<String> resolvePlaceholderSchema(
      Requirement requirement,
      WideTable wideTable,
      Map<String, Object> indicatorGroup) {
    Map<String, Object> promptConfig = asMap(indicatorGroup != null ? indicatorGroup.get("prompt_config") : null);
    Object schema = promptConfig.get("placeholder_schema");
    if (schema instanceof List) {
      List<String> values = new ArrayList<String>();
      for (Object item : (List<?>) schema) {
        if (item != null) {
          values.add(String.valueOf(item));
        }
      }
      if (!values.isEmpty()) {
        return values;
      }
    }

    Map<String, String> variables =
        buildVariables(requirement, wideTable, indicatorGroup, Collections.<String, String>emptyMap(), null);
    return new ArrayList<String>(variables.keySet());
  }

  private Map<String, String> buildVariables(
      Requirement requirement,
      WideTable wideTable,
      Map<String, Object> indicatorGroup,
      Map<String, String> dimensionValues,
      String businessDate) {
    Map<String, String> variables = new LinkedHashMap<String, String>();
    variables.put("requirement.title", safe(requirement != null ? requirement.getTitle() : null));
    variables.put("requirement.business_goal", safe(requirement != null ? requirement.getBusinessGoal() : null));
    variables.put(
        "requirement.background_knowledge",
        safe(requirement != null ? requirement.getBackgroundKnowledge() : null));
    variables.put("requirement.delivery_scope", safe(requirement != null ? requirement.getDeliveryScope() : null));
    variables.put("wide_table.name", safe(wideTable != null ? wideTable.getTitle() : null));
    variables.put("wide_table.description", safe(wideTable != null ? wideTable.getDescription() : null));
    variables.put("wide_table.collection_coverage_mode", safe(wideTable != null ? wideTable.getCollectionCoverageMode() : null));
    variables.put("indicator_group.name", safe(asString(indicatorGroup != null ? indicatorGroup.get("name") : null)));
    variables.put("indicator_group.description", safe(asString(indicatorGroup != null ? indicatorGroup.get("description") : null)));
    variables.put("indicator_list", buildIndicatorList(wideTable, indicatorGroup));

    Map<String, Object> collectionPolicy = parseObjectMap(requirement != null ? requirement.getCollectionPolicyJson() : null);
    variables.put("collection.preferred_sites", joinAny(collectionPolicy.get("preferred_sites")));
    variables.put("collection.search_engines", joinAny(collectionPolicy.get("search_engines")));
    variables.put("collection.source_priority", safe(asString(collectionPolicy.get("source_priority"))));
    variables.put("collection.null_policy", safe(asString(collectionPolicy.get("null_policy"))));
    variables.put("collection.value_format", safe(asString(collectionPolicy.get("value_format"))));
    variables.put("collection.knowledge_bases", joinAny(collectionPolicy.get("knowledge_bases")));

    List<String> dimensionLines = new ArrayList<String>();
    if (dimensionValues != null) {
      for (Map.Entry<String, String> entry : dimensionValues.entrySet()) {
        String key = entry.getKey();
        String value = entry.getValue();
        variables.put(key, safe(value));
        variables.put("dimension." + key, safe(value));
        dimensionLines.add("- " + key + "：" + safe(value));
      }
    }
    if (businessDate != null && businessDate.trim().length() > 0) {
      variables.put("business_date", businessDate.trim());
      variables.put("biz_date", businessDate.trim());
      variables.put("dimension.business_date", businessDate.trim());
      if (!variables.containsKey("dimension.biz_date")) {
        variables.put("dimension.biz_date", businessDate.trim());
      }
      dimensionLines.add("- business_date：" + businessDate.trim());
    }
    variables.put("dimension_lines", dimensionLines.isEmpty() ? "- 无额外维度" : joinLines(dimensionLines));
    return variables;
  }

  private String buildIndicatorList(WideTable wideTable, Map<String, Object> indicatorGroup) {
    Map<String, Object> schema = parseObjectMap(wideTable != null ? wideTable.getSchemaJson() : null);
    List<Object> indicatorColumns = asList(schema.get("indicator_columns"));
    List<String> groupKeys = stringList(indicatorGroup != null ? indicatorGroup.get("indicator_keys") : null);
    if (groupKeys.isEmpty()) {
      groupKeys = stringList(indicatorGroup != null ? indicatorGroup.get("indicator_columns") : null);
    }
    List<String> lines = new ArrayList<String>();
    for (Object item : indicatorColumns) {
      Map<String, Object> column = asMap(item);
      String key = trimToNull(asString(column.get("key")));
      if (key == null || (!groupKeys.isEmpty() && !groupKeys.contains(key))) {
        continue;
      }
      String label = trimToNull(asString(column.get("name")));
      String unit = trimToNull(asString(column.get("unit")));
      String description = trimToNull(asString(column.get("description")));
      StringBuilder builder = new StringBuilder();
      builder.append("- ").append(key);
      if (label != null && !label.equals(key)) {
        builder.append("（").append(label).append("）");
      }
      if (unit != null) {
        builder.append(" [").append(unit).append("]");
      }
      if (description != null) {
        builder.append("：").append(description);
      }
      lines.add(builder.toString());
    }
    if (lines.isEmpty()) {
      return joinAny(groupKeys);
    }
    return joinLines(lines);
  }

  public String renderTemplate(String template, Map<String, String> variables) {
    if (template == null) {
      return "";
    }
    Matcher matcher = PLACEHOLDER_PATTERN.matcher(template);
    StringBuffer buffer = new StringBuffer();
    while (matcher.find()) {
      String key = matcher.group(1);
      String value = variables != null ? variables.get(key) : null;
      matcher.appendReplacement(buffer, Matcher.quoteReplacement(value != null ? value : ""));
    }
    matcher.appendTail(buffer);
    return buffer.toString().trim();
  }

  private Map<String, Object> parseObjectMap(String json) {
    if (json == null || json.trim().length() == 0) {
      return new LinkedHashMap<String, Object>();
    }
    try {
      return objectMapper.readValue(json, MAP_TYPE);
    } catch (Exception ignored) {
      return new LinkedHashMap<String, Object>();
    }
  }

  private Map<String, Object> asMap(Object value) {
    if (value instanceof Map) {
      return (Map<String, Object>) value;
    }
    if (value == null) {
      return new LinkedHashMap<String, Object>();
    }
    try {
      return objectMapper.convertValue(value, MAP_TYPE);
    } catch (IllegalArgumentException ignored) {
      return new LinkedHashMap<String, Object>();
    }
  }

  private List<Object> asList(Object value) {
    if (value instanceof List) {
      return (List<Object>) value;
    }
    if (value == null) {
      return Collections.emptyList();
    }
    try {
      return objectMapper.convertValue(value, LIST_TYPE);
    } catch (IllegalArgumentException ignored) {
      return Collections.emptyList();
    }
  }

  private List<String> stringList(Object value) {
    List<Object> items = asList(value);
    List<String> out = new ArrayList<String>(items.size());
    for (Object item : items) {
      if (item != null) {
        out.add(String.valueOf(item));
      }
    }
    return out;
  }

  private String joinAny(Object value) {
    List<String> values = stringList(value);
    if (values.isEmpty()) {
      return "";
    }
    StringBuilder builder = new StringBuilder();
    for (int i = 0; i < values.size(); i++) {
      if (i > 0) {
        builder.append("、");
      }
      builder.append(values.get(i));
    }
    return builder.toString();
  }

  private String joinLines(List<String> values) {
    StringBuilder builder = new StringBuilder();
    for (int i = 0; i < values.size(); i++) {
      if (i > 0) {
        builder.append("\n");
      }
      builder.append(values.get(i));
    }
    return builder.toString();
  }

  private String safe(String value) {
    return value == null ? "" : value.trim();
  }

  private String trimToNull(String value) {
    if (value == null) {
      return null;
    }
    String trimmed = value.trim();
    return trimmed.length() == 0 ? null : trimmed;
  }

  private String asString(Object value) {
    return value == null ? null : String.valueOf(value);
  }

  public static class PromptRenderResult {
    private String query;
    private String background;
    private String renderedPrompt;
    private String promptTemplate;
    private Map<String, String> promptVariables;

    public String getQuery() {
      return query;
    }

    public void setQuery(String query) {
      this.query = query;
    }

    public String getBackground() {
      return background;
    }

    public void setBackground(String background) {
      this.background = background;
    }

    public String getRenderedPrompt() {
      return renderedPrompt;
    }

    public void setRenderedPrompt(String renderedPrompt) {
      this.renderedPrompt = renderedPrompt;
    }

    public String getPromptTemplate() {
      return promptTemplate;
    }

    public void setPromptTemplate(String promptTemplate) {
      this.promptTemplate = promptTemplate;
    }

    public Map<String, String> getPromptVariables() {
      return promptVariables;
    }

    public void setPromptVariables(Map<String, String> promptVariables) {
      this.promptVariables = promptVariables;
    }
  }
}
