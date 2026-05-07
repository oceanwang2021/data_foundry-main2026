package com.huatai.datafoundry.backend.task.application.event;

public class TaskExecuteRequestedEvent {
  private final String taskId;
  private final String requestId;
  private final String triggerType;
  private final String operator;

  public TaskExecuteRequestedEvent(String taskId, String requestId, String triggerType, String operator) {
    this.taskId = taskId;
    this.requestId = requestId;
    this.triggerType = triggerType;
    this.operator = operator;
  }

  public String getTaskId() {
    return taskId;
  }

  public String getRequestId() {
    return requestId;
  }

  public String getTriggerType() {
    return triggerType;
  }

  public String getOperator() {
    return operator;
  }
}
