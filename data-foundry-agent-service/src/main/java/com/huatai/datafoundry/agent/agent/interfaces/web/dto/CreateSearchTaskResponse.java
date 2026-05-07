package com.huatai.datafoundry.agent.agent.interfaces.web.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

public class CreateSearchTaskResponse {
  @JsonProperty("task_id")
  private String taskId;
  @JsonProperty("trace_id")
  private String traceId;
  @JsonProperty("max_iterations")
  private Integer maxIterations;
  @JsonProperty("prompt_template")
  private String promptTemplate;

  public String getTaskId() {
    return taskId;
  }

  public void setTaskId(String taskId) {
    this.taskId = taskId;
  }

  public String getTraceId() {
    return traceId;
  }

  public void setTraceId(String traceId) {
    this.traceId = traceId;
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
}
