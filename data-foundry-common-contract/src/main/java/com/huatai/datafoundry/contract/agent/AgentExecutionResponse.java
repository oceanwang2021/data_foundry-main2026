package com.huatai.datafoundry.contract.agent;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class AgentExecutionResponse {
  private String taskId;
  private String status;
  private List<AgentIndicatorResult> indicators = new ArrayList<AgentIndicatorResult>();
  private List<RetrievalTaskResult> retrievalTasks = new ArrayList<RetrievalTaskResult>();
  private Integer durationMs;
  private String errorMessage;
  private String externalTaskId;
  private String traceId;
  private String finalReport;
  private List<Map<String, Object>> searchResults = new ArrayList<Map<String, Object>>();
  private Map<String, Object> rawResult;

  public String getTaskId() {
    return taskId;
  }

  public void setTaskId(String taskId) {
    this.taskId = taskId;
  }

  public String getStatus() {
    return status;
  }

  public void setStatus(String status) {
    this.status = status;
  }

  public List<AgentIndicatorResult> getIndicators() {
    return indicators;
  }

  public void setIndicators(List<AgentIndicatorResult> indicators) {
    this.indicators = indicators;
  }

  public List<RetrievalTaskResult> getRetrievalTasks() {
    return retrievalTasks;
  }

  public void setRetrievalTasks(List<RetrievalTaskResult> retrievalTasks) {
    this.retrievalTasks = retrievalTasks;
  }

  public Integer getDurationMs() {
    return durationMs;
  }

  public void setDurationMs(Integer durationMs) {
    this.durationMs = durationMs;
  }

  public String getErrorMessage() {
    return errorMessage;
  }

  public void setErrorMessage(String errorMessage) {
    this.errorMessage = errorMessage;
  }

  public String getExternalTaskId() {
    return externalTaskId;
  }

  public void setExternalTaskId(String externalTaskId) {
    this.externalTaskId = externalTaskId;
  }

  public String getTraceId() {
    return traceId;
  }

  public void setTraceId(String traceId) {
    this.traceId = traceId;
  }

  public String getFinalReport() {
    return finalReport;
  }

  public void setFinalReport(String finalReport) {
    this.finalReport = finalReport;
  }

  public List<Map<String, Object>> getSearchResults() {
    return searchResults;
  }

  public void setSearchResults(List<Map<String, Object>> searchResults) {
    this.searchResults = searchResults;
  }

  public Map<String, Object> getRawResult() {
    return rawResult;
  }

  public void setRawResult(Map<String, Object> rawResult) {
    this.rawResult = rawResult;
  }
}
