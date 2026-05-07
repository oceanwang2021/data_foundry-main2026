package com.huatai.datafoundry.scheduler.schedule.domain.gateway;

import com.huatai.datafoundry.contract.agent.AgentExecutionRequest;
import java.util.List;
import java.util.Map;

public interface BackendGateway {
  void callbackExecutionResult(Map<String, Object> body, String idempotencyKey);

  AgentExecutionRequest fetchTaskAgentRequest(String taskId, String idempotencyKey);

  List<AgentExecutionRequest> fetchTaskGroupAgentRequests(String taskGroupId, String idempotencyKey);
}
