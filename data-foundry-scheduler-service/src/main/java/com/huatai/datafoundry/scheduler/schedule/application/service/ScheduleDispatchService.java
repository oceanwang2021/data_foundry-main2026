package com.huatai.datafoundry.scheduler.schedule.application.service;

import com.huatai.datafoundry.contract.agent.AgentExecutionRequest;
import com.huatai.datafoundry.contract.agent.AgentExecutionResponse;
import com.huatai.datafoundry.scheduler.schedule.domain.gateway.AgentGateway;
import com.huatai.datafoundry.scheduler.schedule.domain.gateway.BackendGateway;
import com.huatai.datafoundry.scheduler.schedule.domain.model.ScheduleJob;
import com.huatai.datafoundry.scheduler.schedule.domain.repository.ScheduleJobRepository;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import javax.annotation.PostConstruct;
import javax.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Service
public class ScheduleDispatchService {
  private static final Logger log = LoggerFactory.getLogger(ScheduleDispatchService.class);

  private final ScheduleJobRepository scheduleJobRepository;
  private final AgentGateway agentGateway;
  private final BackendGateway backendGateway;
  private final int maxConcurrency;
  private final int batchSize;
  private final AtomicInteger inFlight = new AtomicInteger(0);
  private ExecutorService executorService;

  public ScheduleDispatchService(
      ScheduleJobRepository scheduleJobRepository,
      AgentGateway agentGateway,
      BackendGateway backendGateway,
      @Value("${data-foundry.scheduler.dispatch.max-concurrency:5}") int maxConcurrency,
      @Value("${data-foundry.scheduler.dispatch.batch-size:20}") int batchSize) {
    this.scheduleJobRepository = scheduleJobRepository;
    this.agentGateway = agentGateway;
    this.backendGateway = backendGateway;
    this.maxConcurrency = Math.max(1, maxConcurrency);
    this.batchSize = Math.max(1, batchSize);
  }

  @PostConstruct
  public void start() {
    this.executorService = Executors.newFixedThreadPool(maxConcurrency);
  }

  @PreDestroy
  public void stop() {
    if (executorService != null) {
      executorService.shutdownNow();
    }
  }

  @Scheduled(fixedDelayString = "${data-foundry.scheduler.dispatch.fixed-delay-ms:3000}")
  public void dispatchPendingJobs() {
    int available = maxConcurrency - inFlight.get();
    if (available <= 0) {
      return;
    }
    List<ScheduleJob> jobs =
        scheduleJobRepository.listDispatchable(Instant.now().toString(), Math.min(batchSize, available));
    if (jobs == null || jobs.isEmpty()) {
      return;
    }
    for (ScheduleJob job : jobs) {
      if (job == null || job.getId() == null) {
        continue;
      }
      String startedAt = Instant.now().toString();
      if (scheduleJobRepository.markRunning(job.getId(), startedAt) != 1) {
        continue;
      }
      job.setStatus("running");
      job.setStartedAt(startedAt);
      inFlight.incrementAndGet();
      executorService.submit(
          () -> {
            try {
              executeJob(job);
            } finally {
              inFlight.decrementAndGet();
            }
          });
    }
  }

  private void executeJob(ScheduleJob job) {
    try {
      String status = executeAgentRequests(job);
      String endedAt = Instant.now().toString();
      if ("completed".equals(status)) {
        scheduleJobRepository.complete(job.getId(), endedAt, job.getLogRef());
        callbackBackend(job, status, endedAt, null);
      } else {
        if (failOrRetry(job, endedAt, "One or more agent tasks failed")) {
          callbackBackend(job, status, endedAt, "One or more agent tasks failed");
        }
      }
    } catch (Exception ex) {
      String endedAt = Instant.now().toString();
      String message = safeMessage(ex);
      log.warn("Schedule job {} failed: {}", job.getId(), message);
      if (failOrRetry(job, endedAt, message)) {
        try {
          callbackBackend(job, "failed", endedAt, message);
        } catch (Exception ignored) {
          // best-effort
        }
      }
    }
  }

  private String executeAgentRequests(ScheduleJob job) {
    if (notBlank(job.getTaskId())) {
      AgentExecutionRequest req =
          backendGateway.fetchTaskAgentRequest(job.getTaskId(), "schedule-job-request:" + job.getId());
      if (req == null) {
        return "failed";
      }
      req.setRunId(job.getId());
      req.setTaskGroupId(job.getTaskGroupId());
      AgentExecutionResponse resp = agentGateway.execute(req, agentIdempotencyKey(job, req.getTaskId()));
      String taskStatus = isCompleted(resp) ? "completed" : "failed";
      callbackTask(job, req.getTaskId(), taskStatus, resp);
      return taskStatus;
    }

    List<AgentExecutionRequest> requests =
        backendGateway.fetchTaskGroupAgentRequests(job.getTaskGroupId(), "schedule-job-request:" + job.getId());
    if (requests == null || requests.isEmpty()) {
      return "failed";
    }
    boolean allCompleted = true;
    for (AgentExecutionRequest request : requests) {
      if (request == null) {
        allCompleted = false;
        continue;
      }
      request.setRunId(job.getId());
      request.setTaskGroupId(job.getTaskGroupId());
      AgentExecutionResponse resp = agentGateway.execute(request, agentIdempotencyKey(job, request.getTaskId()));
      String taskStatus = isCompleted(resp) ? "completed" : "failed";
      callbackTask(job, request.getTaskId(), taskStatus, resp);
      if (!"completed".equals(taskStatus)) {
        allCompleted = false;
      }
    }
    return allCompleted ? "completed" : "failed";
  }

  private boolean failOrRetry(ScheduleJob job, String endedAt, String errorMessage) {
    int retryCount = job.getRetryCount() != null ? job.getRetryCount().intValue() : 0;
    int maxRetries = job.getMaxRetries() != null ? job.getMaxRetries().intValue() : 3;
    if (retryCount < maxRetries) {
      int nextRetryCount = retryCount + 1;
      String nextRetryAt = Instant.now().plusSeconds(backoffSeconds(nextRetryCount)).toString();
      scheduleJobRepository.rescheduleRetry(job.getId(), nextRetryCount, nextRetryAt, errorMessage);
      job.setRetryCount(Integer.valueOf(nextRetryCount));
      job.setNextRetryAt(nextRetryAt);
      job.setStatus("pending");
      return false;
    }
    scheduleJobRepository.fail(job.getId(), endedAt, job.getLogRef(), errorMessage);
    job.setStatus("failed");
    return true;
  }

  private void callbackBackend(ScheduleJob job, String status, String endedAt, String errorMessage) {
    Map<String, Object> body = new HashMap<String, Object>();
    body.put("schedule_job_id", job.getId());
    body.put("task_group_id", job.getTaskGroupId());
    body.put("task_id", job.getTaskId());
    body.put("status", status);
    body.put("ended_at", endedAt);
    if (errorMessage != null) {
      body.put("error_message", errorMessage);
    }
    backendGateway.callbackExecutionResult(body, "schedule-job-callback:" + job.getId() + ":" + status);
  }

  private void callbackTask(ScheduleJob job, String taskId, String status, AgentExecutionResponse response) {
    if (!notBlank(taskId)) {
      return;
    }
    Map<String, Object> body = new HashMap<String, Object>();
    body.put("schedule_job_id", job.getId());
    body.put("task_group_id", null);
    body.put("task_id", taskId);
    body.put("status", status);
    body.put("ended_at", Instant.now().toString());
    if (response != null) {
      body.put("indicators", response.getIndicators());
      body.put("agent_response", response);
      body.put("error_message", response.getErrorMessage());
    }
    backendGateway.callbackExecutionResult(body, "schedule-job-task-callback:" + job.getId() + ":" + taskId + ":" + status);
  }

  private static boolean isCompleted(AgentExecutionResponse response) {
    return response != null && "completed".equalsIgnoreCase(response.getStatus());
  }

  private static String agentIdempotencyKey(ScheduleJob job, String taskId) {
    return "schedule-job:" + job.getId() + ":" + (taskId != null ? taskId : "group");
  }

  private static boolean notBlank(String value) {
    return value != null && value.trim().length() > 0;
  }

  private static long backoffSeconds(int retryCount) {
    if (retryCount <= 1) return 60L;
    if (retryCount == 2) return 300L;
    return 900L;
  }

  private static String safeMessage(Exception ex) {
    if (ex == null || ex.getMessage() == null) {
      return "Unknown scheduler error";
    }
    String message = ex.getMessage();
    return message.length() > 1000 ? message.substring(0, 1000) : message;
  }
}
