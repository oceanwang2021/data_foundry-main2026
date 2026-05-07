package com.huatai.datafoundry.agent.agent.application.service;

import com.huatai.datafoundry.agent.agent.domain.model.SearchTask;
import com.huatai.datafoundry.agent.agent.interfaces.web.dto.CreateSearchTaskRequest;
import com.huatai.datafoundry.agent.agent.interfaces.web.dto.CreateSearchTaskResponse;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class SearchTaskAppService {
  private static final ConcurrentHashMap<String, SearchTask> TASK_STORE =
      new ConcurrentHashMap<String, SearchTask>();

  private final int defaultMaxIterations;
  private final String defaultPromptTemplate;

  public SearchTaskAppService(
      @Value("${datafoundry.search.default-max-iterations:3}") int defaultMaxIterations,
      @Value("${datafoundry.search.default-prompt-template:default_prompts}")
          String defaultPromptTemplate) {
    this.defaultMaxIterations = defaultMaxIterations;
    this.defaultPromptTemplate = defaultPromptTemplate;
  }

  public CreateSearchTaskResponse createTask(CreateSearchTaskRequest request) {
    if (request == null) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Request body is required");
    }

    String query = trimToNull(request.getQuery());
    if (query == null) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "query is required");
    }

    int maxIterations =
        request.getMaxIterations() != null ? request.getMaxIterations().intValue() : defaultMaxIterations;
    if (maxIterations < 1 || maxIterations > 10) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "max_iterations must be between 1 and 10");
    }

    String taskId = UUID.randomUUID().toString();
    String traceId = trimToNull(request.getTraceId());
    if (traceId == null) {
      traceId = buildTraceId();
    }

    SearchTask task = new SearchTask();
    task.setTaskId(taskId);
    task.setTraceId(traceId);
    task.setQuery(query);
    task.setBackground(trimToNull(request.getBackground()));
    task.setUserId(trimToNull(request.getUserId()));
    task.setMaxIterations(Integer.valueOf(maxIterations));
    task.setPromptTemplate(resolvePromptTemplate(request.getPromptTemplate()));
    task.setRequireSchemaApproval(Boolean.TRUE.equals(request.getRequireSchemaApproval()));
    task.setStatus("pending");
    task.setProgress(Double.valueOf(0.0d));
    task.setCurrentStep(null);
    String now = Instant.now().toString();
    task.setCreatedAt(now);
    task.setUpdatedAt(now);
    TASK_STORE.put(taskId, task);

    CreateSearchTaskResponse response = new CreateSearchTaskResponse();
    response.setTaskId(task.getTaskId());
    response.setTraceId(task.getTraceId());
    response.setMaxIterations(task.getMaxIterations());
    response.setPromptTemplate(task.getPromptTemplate());
    return response;
  }

  static String trimToNull(String value) {
    if (value == null) {
      return null;
    }
    String trimmed = value.trim();
    return trimmed.isEmpty() ? null : trimmed;
  }

  private String resolvePromptTemplate(String promptTemplate) {
    String normalized = trimToNull(promptTemplate);
    return normalized != null ? normalized : defaultPromptTemplate;
  }

  private static String buildTraceId() {
    String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
    return "trace_" + System.currentTimeMillis() + "_" + suffix;
  }
}
