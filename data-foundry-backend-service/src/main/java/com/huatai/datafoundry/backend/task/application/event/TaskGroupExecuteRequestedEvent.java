package com.huatai.datafoundry.backend.task.application.event;

public class TaskGroupExecuteRequestedEvent {
  private final String taskGroupId;
  private final String requestId;
  private final String triggerType;
  private final String operator;

  public TaskGroupExecuteRequestedEvent(String taskGroupId, String requestId, String triggerType, String operator) {
    this.taskGroupId = taskGroupId;
    this.requestId = requestId;
    this.triggerType = triggerType;
    this.operator = operator;
  }

  public String getTaskGroupId() {
    return taskGroupId;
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
