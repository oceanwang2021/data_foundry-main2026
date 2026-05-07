package com.huatai.datafoundry.agent.agent.interfaces.web.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

public class CreateSearchTaskRequest {
  private String query;
  private String background;
  @JsonProperty("trace_id")
  private String traceId;
  @JsonProperty("user_id")
  private String userId;
  @JsonProperty("max_iterations")
  private Integer maxIterations;
  @JsonProperty("prompt_template")
  private String promptTemplate;
  @JsonProperty("require_schema_approval")
  private Boolean requireSchemaApproval;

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

  public String getTraceId() {
    return traceId;
  }

  public void setTraceId(String traceId) {
    this.traceId = traceId;
  }

  public String getUserId() {
    return userId;
  }

  public void setUserId(String userId) {
    this.userId = userId;
  }

  public Integer getMaxIterations() {
    return maxIterations;
  }

  public void setMaxIterations(Integer maxIterations) {
    this.maxIterations = maxIterations;
  }

  public String getPromptTemplate() {
    return promptTemplate;
  }

  public void setPromptTemplate(String promptTemplate) {
    this.promptTemplate = promptTemplate;
  }

  public Boolean getRequireSchemaApproval() {
    return requireSchemaApproval;
  }

  public void setRequireSchemaApproval(Boolean requireSchemaApproval) {
    this.requireSchemaApproval = requireSchemaApproval;
  }
}
