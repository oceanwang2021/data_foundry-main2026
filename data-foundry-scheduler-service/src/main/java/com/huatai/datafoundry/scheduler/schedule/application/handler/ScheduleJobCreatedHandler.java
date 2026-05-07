package com.huatai.datafoundry.scheduler.schedule.application.handler;

import com.huatai.datafoundry.contract.agent.AgentExecutionRequest;
import com.huatai.datafoundry.contract.agent.AgentExecutionResponse;
import com.huatai.datafoundry.scheduler.schedule.application.event.ScheduleJobCreatedEvent;
import com.huatai.datafoundry.scheduler.schedule.domain.gateway.BackendGateway;
import com.huatai.datafoundry.scheduler.schedule.domain.gateway.AgentGateway;
import com.huatai.datafoundry.scheduler.schedule.domain.model.ScheduleJob;
import com.huatai.datafoundry.scheduler.schedule.domain.repository.ScheduleJobRepository;
import java.time.Instant;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class ScheduleJobCreatedHandler {
  private static final Logger log = LoggerFactory.getLogger(ScheduleJobCreatedHandler.class);
  private final ScheduleJobRepository scheduleJobRepository;
  private final AgentGateway agentGateway;
  private final BackendGateway backendGateway;

  public ScheduleJobCreatedHandler(
      ScheduleJobRepository scheduleJobRepository,
      AgentGateway agentGateway,
      BackendGateway backendGateway) {
    this.scheduleJobRepository = scheduleJobRepository;
    this.agentGateway = agentGateway;
    this.backendGateway = backendGateway;
  }

  @Transactional
  @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
  public void onCreated(ScheduleJobCreatedEvent event) {
    if (event == null || event.getJobId() == null) return;
    String jobId = event.getJobId();
    ScheduleJob record = scheduleJobRepository.get(jobId);
    if (record == null) return;

    try {
      String status = executeAgentRequests(record, jobId);
      String endedAt = Instant.now().toString();
      scheduleJobRepository.updateStatus(jobId, status, endedAt, record.getLogRef());
      callbackBackend(record, status, endedAt);
    } catch (Exception ex) {
      log.warn("Agent execution failed for job {}: {}", jobId, ex.getMessage());
      String endedAt = Instant.now().toString();
      scheduleJobRepository.updateStatus(jobId, "failed", endedAt, record.getLogRef());
      try {
        callbackBackend(record, "failed", endedAt);
      } catch (Exception ignored) {
        // best-effort
      }
    }
  }

  private String executeAgentRequests(ScheduleJob record, String jobId) {
    if (record.getTaskId() != null && record.getTaskId().trim().length() > 0) {
      AgentExecutionRequest req =
          backendGateway.fetchTaskAgentRequest(record.getTaskId(), "schedule-job-request:" + jobId);
      if (req == null) {
        return "failed";
      }
      req.setRunId(jobId);
      AgentExecutionResponse resp = agentGateway.execute(req, "schedule-job:" + jobId + ":" + req.getTaskId());
      String taskStatus = resp != null && "completed".equalsIgnoreCase(resp.getStatus()) ? "completed" : "failed";
      callbackTask(record, req.getTaskId(), taskStatus, resp);
      return taskStatus;
    }

    List<AgentExecutionRequest> requests =
        backendGateway.fetchTaskGroupAgentRequests(record.getTaskGroupId(), "schedule-job-request:" + jobId);
    if (requests == null || requests.isEmpty()) {
      return "failed";
    }
    boolean allCompleted = true;
    for (AgentExecutionRequest request : requests) {
      if (request == null) {
        allCompleted = false;
        continue;
      }
      request.setRunId(jobId);
      request.setTaskGroupId(record.getTaskGroupId());
      AgentExecutionResponse resp =
          agentGateway.execute(request, "schedule-job:" + jobId + ":" + request.getTaskId());
      String taskStatus = resp != null && "completed".equalsIgnoreCase(resp.getStatus()) ? "completed" : "failed";
      callbackTask(record, request.getTaskId(), taskStatus, resp);
      if (!"completed".equals(taskStatus)) {
        allCompleted = false;
      }
    }
    return allCompleted ? "completed" : "failed";
  }

  private void callbackBackend(ScheduleJob record, String status, String endedAt) {
    if (record == null) return;
    Map<String, Object> body = new HashMap<String, Object>();
    body.put("schedule_job_id", record.getId());
    body.put("task_group_id", record.getTaskGroupId());
    body.put("task_id", record.getTaskId());
    body.put("status", status);
    body.put("ended_at", endedAt);

    String idem = "schedule-job-callback:" + record.getId();
    try {
      backendGateway.callbackExecutionResult(body, idem);
    } catch (Exception ex) {
      log.warn("Backend callback failed for job {}: {}", record.getId(), ex.getMessage());
    }
  }

  private void callbackTask(ScheduleJob record, String taskId, String status, AgentExecutionResponse response) {
    if (taskId == null || taskId.trim().length() == 0) {
      return;
    }
    Map<String, Object> body = new HashMap<String, Object>();
    body.put("schedule_job_id", record.getId());
    body.put("task_group_id", null);
    body.put("task_id", taskId);
    body.put("status", status);
    body.put("ended_at", Instant.now().toString());
    if (response != null) {
      body.put("indicators", response.getIndicators());
      body.put("agent_response", response);
    }
    try {
      backendGateway.callbackExecutionResult(body, "schedule-job-task-callback:" + record.getId() + ":" + taskId);
    } catch (Exception ex) {
      log.warn("Backend task callback failed for job {} task {}: {}", record.getId(), taskId, ex.getMessage());
    }
  }
}
