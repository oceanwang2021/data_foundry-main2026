package com.huatai.datafoundry.backend.task.application.command;

import java.util.List;
import java.util.Map;

public class SchedulerExecutionCallbackCommand {
  private String scheduleJobId;
  private String taskGroupId;
  private String taskId;
  private String status;
  private String endedAt;
  private List<Map<String, Object>> indicators;
  private Map<String, Object> agentResponse;

  public String getScheduleJobId() {
    return scheduleJobId;
  }

  public void setScheduleJobId(String scheduleJobId) {
    this.scheduleJobId = scheduleJobId;
  }

  public String getTaskGroupId() {
    return taskGroupId;
  }

  public void setTaskGroupId(String taskGroupId) {
    this.taskGroupId = taskGroupId;
  }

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

  public String getEndedAt() {
    return endedAt;
  }

  public void setEndedAt(String endedAt) {
    this.endedAt = endedAt;
  }

  public List<Map<String, Object>> getIndicators() {
    return indicators;
  }

  public void setIndicators(List<Map<String, Object>> indicators) {
    this.indicators = indicators;
  }

  public Map<String, Object> getAgentResponse() {
    return agentResponse;
  }

  public void setAgentResponse(Map<String, Object> agentResponse) {
    this.agentResponse = agentResponse;
  }
}
