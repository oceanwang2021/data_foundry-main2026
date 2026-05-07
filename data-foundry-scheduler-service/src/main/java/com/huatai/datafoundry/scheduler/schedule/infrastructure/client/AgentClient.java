package com.huatai.datafoundry.scheduler.schedule.infrastructure.client;

import com.huatai.datafoundry.contract.agent.AgentExecutionRequest;
import com.huatai.datafoundry.contract.agent.AgentExecutionResponse;
import com.huatai.datafoundry.contract.agent.NarrowIndicatorRow;
import com.huatai.datafoundry.contract.agent.RetrievalTaskResult;
import com.huatai.datafoundry.scheduler.schedule.domain.gateway.AgentGateway;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.net.URI;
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
public class AgentClient implements AgentGateway {
  private final RestTemplate restTemplate;
  private final String agentBaseUrl;
  private final String protocol;
  private final int maxIterations;
  private final boolean requireSchemaApproval;
  private final long pollIntervalMs;
  private final long maxWaitMs;

  public AgentClient(
      @Qualifier("agentRestTemplate") RestTemplate restTemplate,
      @Value("${data-foundry.agent.base-url:http://127.0.0.1:8100}") String agentBaseUrl,
      @Value("${data-foundry.agent.protocol:execution-api}") String protocol,
      @Value("${data-foundry.agent.search.max-iterations:2}") int maxIterations,
      @Value("${data-foundry.agent.search.require-schema-approval:false}") boolean requireSchemaApproval,
      @Value("${data-foundry.agent.search.poll-interval-ms:5000}") long pollIntervalMs,
      @Value("${data-foundry.agent.search.max-wait-ms:600000}") long maxWaitMs) {
    this.restTemplate = restTemplate;
    this.agentBaseUrl = trimTrailingSlash(agentBaseUrl);
    this.protocol = protocol;
    this.maxIterations = Math.max(1, Math.min(10, maxIterations));
    this.requireSchemaApproval = requireSchemaApproval;
    this.pollIntervalMs = Math.max(1000L, pollIntervalMs);
    this.maxWaitMs = Math.max(this.pollIntervalMs, maxWaitMs);
  }

  @Override
  public AgentExecutionResponse execute(AgentExecutionRequest request, String idempotencyKey) {
    if (request == null) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid agent request");
    }

    if ("search-api".equalsIgnoreCase(protocol)) {
      return executeSearchApi(request, idempotencyKey);
    }
    return executeExecutionApi(request, idempotencyKey);
  }

  private AgentExecutionResponse executeExecutionApi(AgentExecutionRequest request, String idempotencyKey) {
    try {
      ResponseEntity<AgentExecutionResponse> response =
          withRetry(
              () ->
                  restTemplate.exchange(
                      URI.create(agentBaseUrl + "/agent/executions"),
                      HttpMethod.POST,
                      new HttpEntity<AgentExecutionRequest>(request, jsonHeaders(idempotencyKey)),
                      AgentExecutionResponse.class));
      return response.getBody();
    } catch (HttpStatusCodeException ex) {
      throw translateDownstream(ex);
    } catch (RestClientException ex) {
      throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Agent service unavailable", ex);
    }
  }

  private AgentExecutionResponse executeSearchApi(AgentExecutionRequest request, String idempotencyKey) {
    String query = firstNotBlank(request.getRenderedPrompt(), request.getQuery());
    if (query == null) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Agent query is empty");
    }

    Map<String, Object> body = new LinkedHashMap<String, Object>();
    body.put("query", query);
    if (notBlank(request.getBackground())) {
      body.put("background", request.getBackground());
    }
    body.put("trace_id", firstNotBlank(request.getRunId(), request.getTaskId(), idempotencyKey));
    body.put("user_id", firstNotBlank(request.getDefaultAgent(), "data-foundry"));
    body.put("max_iterations", Integer.valueOf(maxIterations));
    if (notBlank(request.getPromptTemplate())) {
      body.put("prompt_template", request.getPromptTemplate());
    }
    body.put("require_schema_approval", Boolean.valueOf(requireSchemaApproval));

    Map<String, Object> created = postMap("/api/search", body, idempotencyKey);
    Map<String, Object> createData = dataMap(created);
    String externalTaskId = asString(createData.get("task_id"));
    if (!notBlank(externalTaskId)) {
      throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Agent search response missing task_id");
    }

    Map<String, Object> statusData = waitUntilTerminal(externalTaskId, idempotencyKey);
    String status = asString(statusData.get("status"));
    if ("failed".equalsIgnoreCase(status)) {
      AgentExecutionResponse failed = new AgentExecutionResponse();
      failed.setTaskId(request.getTaskId());
      failed.setExternalTaskId(externalTaskId);
      failed.setTraceId(asString(firstNonNull(statusData.get("trace_id"), createData.get("trace_id"))));
      failed.setStatus("failed");
      failed.setErrorMessage("Agent task failed: " + statusData);
      failed.setRawResult(statusData);
      return failed;
    }

    Map<String, Object> result = getMap("/api/task/" + externalTaskId + "/result", idempotencyKey);
    Map<String, Object> resultData = dataMap(result);
    AgentExecutionResponse response = new AgentExecutionResponse();
    response.setTaskId(request.getTaskId());
    response.setExternalTaskId(externalTaskId);
    response.setTraceId(asString(firstNonNull(resultData.get("trace_id"), createData.get("trace_id"))));
    response.setStatus("completed");
    response.setFinalReport(asString(resultData.get("final_report")));
    response.setSearchResults(searchResults(resultData.get("search_results")));
    response.setRetrievalTasks(toRetrievalTasks(response.getSearchResults(), request));
    response.setRawResult(resultData);
    response.setDurationMs(durationMs(resultData.get("created_at"), resultData.get("completed_at")));
    return response;
  }

  private Map<String, Object> waitUntilTerminal(String externalTaskId, String idempotencyKey) {
    Instant deadline = Instant.now().plusMillis(maxWaitMs);
    while (!Instant.now().isAfter(deadline)) {
      Map<String, Object> statusBody = getMap("/api/task/" + externalTaskId + "/status", idempotencyKey);
      Map<String, Object> statusData = dataMap(statusBody);
      String status = asString(statusData.get("status"));
      if ("completed".equalsIgnoreCase(status) || "failed".equalsIgnoreCase(status)) {
        return statusData;
      }
      sleepQuietly(pollIntervalMs);
    }
    throw new ResponseStatusException(HttpStatus.GATEWAY_TIMEOUT, "Agent task polling timeout: " + externalTaskId);
  }

  private Map<String, Object> postMap(String path, Map<String, Object> body, String idempotencyKey) {
    try {
      ResponseEntity<Map> response =
          withRetry(
              () ->
                  restTemplate.exchange(
                      URI.create(agentBaseUrl + path),
                      HttpMethod.POST,
                      new HttpEntity<Map<String, Object>>(body, jsonHeaders(idempotencyKey)),
                      Map.class));
      return response.getBody() == null ? new LinkedHashMap<String, Object>() : (Map<String, Object>) response.getBody();
    } catch (HttpStatusCodeException ex) {
      throw translateDownstream(ex);
    } catch (RestClientException ex) {
      throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Agent service unavailable", ex);
    }
  }

  private Map<String, Object> getMap(String path, String idempotencyKey) {
    try {
      ResponseEntity<Map> response =
          withRetry(
              () ->
                  restTemplate.exchange(
                      URI.create(agentBaseUrl + path),
                      HttpMethod.GET,
                      new HttpEntity<Void>(jsonHeaders(idempotencyKey)),
                      Map.class));
      return response.getBody() == null ? new LinkedHashMap<String, Object>() : (Map<String, Object>) response.getBody();
    } catch (HttpStatusCodeException ex) {
      throw translateDownstream(ex);
    } catch (RestClientException ex) {
      throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Agent service unavailable", ex);
    }
  }

  private static HttpHeaders jsonHeaders(String idempotencyKey) {
    HttpHeaders headers = new HttpHeaders();
    headers.add("Content-Type", "application/json");
    if (idempotencyKey != null && idempotencyKey.trim().length() > 0) {
      headers.add("X-Idempotency-Key", idempotencyKey.trim());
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
    String detail = safeSnippet(ex.getResponseBodyAsString());
    if (status.is4xxClientError()) {
      return new ResponseStatusException(status, "Agent request rejected" + detail);
    }
    return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Agent service unavailable" + detail);
  }

  private static String safeSnippet(String raw) {
    if (raw == null) return "";
    String s = raw.trim();
    if (s.isEmpty()) return "";
    if (s.length() > 200) {
      s = s.substring(0, 200) + "...";
    }
    return " (downstream=" + s + ")";
  }

  private static <T> T withRetry(RetryableSupplier<T> supplier) {
    int attempts = 0;
    while (true) {
      attempts++;
      try {
        return supplier.get();
      } catch (RestClientException ex) {
        if (attempts >= 3) {
          throw ex;
        }
        sleepQuietly(attempts == 1 ? 100 : 300);
      }
    }
  }

  private static void sleepQuietly(long ms) {
    try {
      Thread.sleep(ms);
    } catch (InterruptedException ignored) {
      Thread.currentThread().interrupt();
    }
  }

  private static Map<String, Object> dataMap(Map<String, Object> body) {
    Object data = body == null ? null : body.get("data");
    if (data instanceof Map) {
      return (Map<String, Object>) data;
    }
    return new LinkedHashMap<String, Object>();
  }

  private static List<Map<String, Object>> searchResults(Object value) {
    List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
    if (!(value instanceof List)) {
      return out;
    }
    for (Object item : (List<?>) value) {
      if (item instanceof Map) {
        out.add((Map<String, Object>) item);
      }
    }
    return out;
  }

  private static List<RetrievalTaskResult> toRetrievalTasks(
      List<Map<String, Object>> searchResults, AgentExecutionRequest request) {
    List<RetrievalTaskResult> out = new ArrayList<RetrievalTaskResult>();
    if (searchResults == null) {
      return out;
    }
    for (Map<String, Object> item : searchResults) {
      RetrievalTaskResult task = new RetrievalTaskResult();
      task.setQuery(firstNotBlank(asString(item.get("title")), request.getQuery()));
      task.setStatus("completed");
      NarrowIndicatorRow row = new NarrowIndicatorRow();
      row.setSourceUrl(asString(item.get("url")));
      row.setSourceSite(asString(item.get("title")));
      row.setQuoteText(asString(item.get("content")));
      row.setDimensionValues(request.getDimensionValues());
      task.setNarrowRow(row);
      out.add(task);
    }
    return out;
  }

  private static Integer durationMs(Object createdAt, Object completedAt) {
    try {
      if (createdAt == null || completedAt == null) {
        return null;
      }
      Instant created = Instant.parse(String.valueOf(createdAt).replace(" ", "T") + suffixZ(createdAt));
      Instant completed = Instant.parse(String.valueOf(completedAt).replace(" ", "T") + suffixZ(completedAt));
      long ms = Duration.between(created, completed).toMillis();
      return ms >= 0 && ms <= Integer.MAX_VALUE ? Integer.valueOf((int) ms) : null;
    } catch (Exception ignored) {
      return null;
    }
  }

  private static String suffixZ(Object value) {
    String raw = String.valueOf(value);
    return raw.endsWith("Z") || raw.contains("+") ? "" : "Z";
  }

  private static String trimTrailingSlash(String value) {
    if (value == null) {
      return "";
    }
    String out = value.trim();
    while (out.endsWith("/")) {
      out = out.substring(0, out.length() - 1);
    }
    return out;
  }

  private static boolean notBlank(String value) {
    return value != null && value.trim().length() > 0;
  }

  private static String firstNotBlank(String first, String second) {
    return notBlank(first) ? first.trim() : (notBlank(second) ? second.trim() : null);
  }

  private static String firstNotBlank(String first, String second, String third) {
    String value = firstNotBlank(first, second);
    return value != null ? value : (notBlank(third) ? third.trim() : null);
  }

  private static Object firstNonNull(Object first, Object second) {
    return first != null ? first : second;
  }

  private static String asString(Object value) {
    return value == null ? null : String.valueOf(value);
  }

  private interface RetryableSupplier<T> {
    T get();
  }
}
