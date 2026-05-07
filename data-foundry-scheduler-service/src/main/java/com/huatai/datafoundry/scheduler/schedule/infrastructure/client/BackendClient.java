package com.huatai.datafoundry.scheduler.schedule.infrastructure.client;

import com.huatai.datafoundry.contract.agent.AgentExecutionRequest;
import com.huatai.datafoundry.scheduler.schedule.domain.gateway.BackendGateway;
import java.net.URI;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.server.ResponseStatusException;

@Component
public class BackendClient implements BackendGateway {
  private final RestTemplate restTemplate;
  private final String backendBaseUrl;
  private final String callbackToken;

  public BackendClient(
      @Qualifier("backendRestTemplate") RestTemplate restTemplate,
      @Value("${data-foundry.backend.base-url:http://127.0.0.1:8000}") String backendBaseUrl,
      @Value("${data-foundry.backend.callback-token:}") String callbackToken) {
    this.restTemplate = restTemplate;
    this.backendBaseUrl = backendBaseUrl;
    this.callbackToken = callbackToken;
  }

  @Override
  public void callbackExecutionResult(Map<String, Object> body, String idempotencyKey) {
    if (body == null) {
      return;
    }
    HttpHeaders headers = new HttpHeaders();
    headers.add("Content-Type", "application/json");
    if (idempotencyKey != null && idempotencyKey.trim().length() > 0) {
      headers.add("X-Idempotency-Key", idempotencyKey.trim());
    }
    if (callbackToken != null && callbackToken.trim().length() > 0) {
      headers.add("X-Internal-Token", callbackToken.trim());
    }

    try {
      ResponseEntity<Object> response =
          restTemplate.exchange(
              URI.create(backendBaseUrl + "/internal/scheduler/executions/callback"),
              HttpMethod.POST,
              new HttpEntity<Object>(body, headers),
              Object.class);
      if (response.getStatusCode().is2xxSuccessful()) {
        return;
      }
      throw new ResponseStatusException(
          HttpStatus.SERVICE_UNAVAILABLE, "Backend callback rejected: " + response.getStatusCode());
    } catch (HttpStatusCodeException ex) {
      throw translateDownstream(ex);
    } catch (RestClientException ex) {
      throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Backend service unavailable", ex);
    }
  }

  @Override
  public AgentExecutionRequest fetchTaskAgentRequest(String taskId, String idempotencyKey) {
    if (taskId == null || taskId.trim().length() == 0) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Task id is required");
    }
    try {
      ResponseEntity<AgentExecutionRequest> response =
          restTemplate.exchange(
              URI.create(backendBaseUrl + "/internal/scheduler/tasks/" + taskId.trim() + "/agent-request"),
              HttpMethod.GET,
              new HttpEntity<Object>(null, buildHeaders(idempotencyKey)),
              AgentExecutionRequest.class);
      return response.getBody();
    } catch (HttpStatusCodeException ex) {
      throw translateDownstream(ex);
    } catch (RestClientException ex) {
      throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Backend service unavailable", ex);
    }
  }

  @Override
  public List<AgentExecutionRequest> fetchTaskGroupAgentRequests(String taskGroupId, String idempotencyKey) {
    if (taskGroupId == null || taskGroupId.trim().length() == 0) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "TaskGroup id is required");
    }
    try {
      ResponseEntity<AgentExecutionRequest[]> response =
          restTemplate.exchange(
              URI.create(backendBaseUrl + "/internal/scheduler/task-groups/" + taskGroupId.trim() + "/agent-requests"),
              HttpMethod.GET,
              new HttpEntity<Object>(null, buildHeaders(idempotencyKey)),
              AgentExecutionRequest[].class);
      AgentExecutionRequest[] body = response.getBody();
      return body == null ? Collections.<AgentExecutionRequest>emptyList() : Arrays.asList(body);
    } catch (HttpStatusCodeException ex) {
      throw translateDownstream(ex);
    } catch (RestClientException ex) {
      throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Backend service unavailable", ex);
    }
  }

  private HttpHeaders buildHeaders(String idempotencyKey) {
    HttpHeaders headers = new HttpHeaders();
    headers.add("Content-Type", "application/json");
    if (idempotencyKey != null && idempotencyKey.trim().length() > 0) {
      headers.add("X-Idempotency-Key", idempotencyKey.trim());
    }
    if (callbackToken != null && callbackToken.trim().length() > 0) {
      headers.add("X-Internal-Token", callbackToken.trim());
    }
    return headers;
  }

  private ResponseStatusException translateDownstream(HttpStatusCodeException ex) {
    HttpStatus status;
    try {
      status = HttpStatus.valueOf(ex.getRawStatusCode());
    } catch (Exception ignored) {
      status = HttpStatus.SERVICE_UNAVAILABLE;
    }
    if (status.is4xxClientError()) {
      return new ResponseStatusException(status, "Backend callback rejected");
    }
    return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Backend service unavailable");
  }
}
