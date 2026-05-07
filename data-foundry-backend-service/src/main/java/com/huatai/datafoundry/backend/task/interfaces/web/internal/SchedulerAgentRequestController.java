package com.huatai.datafoundry.backend.task.interfaces.web.internal;

import com.huatai.datafoundry.backend.task.application.service.AgentExecutionRequestAppService;
import com.huatai.datafoundry.backend.task.infrastructure.config.InternalCallbackProperties;
import com.huatai.datafoundry.contract.agent.AgentExecutionRequest;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/internal/scheduler")
public class SchedulerAgentRequestController {
  private final AgentExecutionRequestAppService agentExecutionRequestAppService;
  private final InternalCallbackProperties callbackProperties;

  public SchedulerAgentRequestController(
      AgentExecutionRequestAppService agentExecutionRequestAppService,
      InternalCallbackProperties callbackProperties) {
    this.agentExecutionRequestAppService = agentExecutionRequestAppService;
    this.callbackProperties = callbackProperties;
  }

  @GetMapping("/tasks/{taskId}/agent-request")
  public AgentExecutionRequest getTaskAgentRequest(
      @RequestHeader(value = "X-Internal-Token", required = false) String internalToken,
      @PathVariable("taskId") String taskId) {
    assertAuthorized(internalToken);
    return agentExecutionRequestAppService.buildForTask(taskId);
  }

  @GetMapping("/task-groups/{taskGroupId}/agent-requests")
  public List<AgentExecutionRequest> getTaskGroupAgentRequests(
      @RequestHeader(value = "X-Internal-Token", required = false) String internalToken,
      @PathVariable("taskGroupId") String taskGroupId) {
    assertAuthorized(internalToken);
    return agentExecutionRequestAppService.buildForTaskGroup(taskGroupId);
  }

  private void assertAuthorized(String internalToken) {
    if (callbackProperties != null && callbackProperties.isRequireToken()) {
      String expected = callbackProperties.getToken();
      if (expected == null || expected.trim().length() == 0) {
        throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Callback token not configured");
      }
      String actual = internalToken == null ? "" : internalToken.trim();
      if (!expected.equals(actual)) {
        throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Unauthorized");
      }
    }
  }
}
