package com.huatai.datafoundry.scheduler.schedule.infrastructure.repository;

import com.huatai.datafoundry.scheduler.schedule.domain.model.ScheduleJob;
import com.huatai.datafoundry.scheduler.schedule.domain.repository.ScheduleJobRepository;
import com.huatai.datafoundry.scheduler.schedule.infrastructure.persistence.mybatis.mapper.ScheduleJobMapper;
import com.huatai.datafoundry.scheduler.schedule.infrastructure.persistence.mybatis.record.ScheduleJobRecord;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Repository;

@Repository
public class MybatisScheduleJobRepository implements ScheduleJobRepository {
  private final ScheduleJobMapper mapper;

  public MybatisScheduleJobRepository(ScheduleJobMapper mapper) {
    this.mapper = mapper;
  }

  @Override
  public List<ScheduleJob> list(String triggerType, String status) {
    List<ScheduleJobRecord> records = mapper.list(triggerType, status);
    if (records == null) return new ArrayList<ScheduleJob>();
    List<ScheduleJob> out = new ArrayList<ScheduleJob>(records.size());
    for (ScheduleJobRecord r : records) {
      if (r == null) continue;
      out.add(toDomain(r));
    }
    return out;
  }

  @Override
  public List<ScheduleJob> listDispatchable(String now, int limit) {
    List<ScheduleJobRecord> records = mapper.listDispatchable(now, limit);
    if (records == null) return new ArrayList<ScheduleJob>();
    List<ScheduleJob> out = new ArrayList<ScheduleJob>(records.size());
    for (ScheduleJobRecord r : records) {
      if (r == null) continue;
      out.add(toDomain(r));
    }
    return out;
  }

  @Override
  public ScheduleJob get(String jobId) {
    ScheduleJobRecord record = mapper.get(jobId);
    return record != null ? toDomain(record) : null;
  }

  @Override
  public int insert(ScheduleJob scheduleJob) {
    return mapper.insert(toRecord(scheduleJob));
  }

  @Override
  public int markRunning(String jobId, String startedAt) {
    return mapper.markRunning(jobId, startedAt);
  }

  @Override
  public int updateStatus(String jobId, String status, String endedAt, String logRef) {
    return mapper.updateStatus(jobId, status, endedAt, logRef);
  }

  @Override
  public int complete(String jobId, String endedAt, String logRef) {
    return mapper.complete(jobId, endedAt, logRef);
  }

  @Override
  public int fail(String jobId, String endedAt, String logRef, String errorMessage) {
    return mapper.fail(jobId, endedAt, logRef, errorMessage);
  }

  @Override
  public int rescheduleRetry(String jobId, int retryCount, String nextRetryAt, String errorMessage) {
    return mapper.rescheduleRetry(jobId, retryCount, nextRetryAt, errorMessage);
  }

  private static ScheduleJob toDomain(ScheduleJobRecord record) {
    ScheduleJob job = new ScheduleJob();
    job.setId(record.getId());
    job.setTaskGroupId(record.getTaskGroupId());
    job.setTaskId(record.getTaskId());
    job.setTriggerType(record.getTriggerType());
    job.setStatus(record.getStatus());
    job.setStartedAt(record.getStartedAt());
    job.setEndedAt(record.getEndedAt());
    job.setOperator(record.getOperator());
    job.setPlannedAt(record.getPlannedAt());
    job.setRetryCount(record.getRetryCount());
    job.setMaxRetries(record.getMaxRetries());
    job.setNextRetryAt(record.getNextRetryAt());
    job.setIdempotencyKey(record.getIdempotencyKey());
    job.setLogRef(record.getLogRef());
    job.setErrorMessage(record.getErrorMessage());
    return job;
  }

  private static ScheduleJobRecord toRecord(ScheduleJob job) {
    if (job == null) return null;
    ScheduleJobRecord record = new ScheduleJobRecord();
    record.setId(job.getId());
    record.setTaskGroupId(job.getTaskGroupId());
    record.setTaskId(job.getTaskId());
    record.setTriggerType(job.getTriggerType());
    record.setStatus(job.getStatus());
    record.setStartedAt(job.getStartedAt());
    record.setEndedAt(job.getEndedAt());
    record.setOperator(job.getOperator());
    record.setPlannedAt(job.getPlannedAt());
    record.setRetryCount(job.getRetryCount());
    record.setMaxRetries(job.getMaxRetries());
    record.setNextRetryAt(job.getNextRetryAt());
    record.setIdempotencyKey(job.getIdempotencyKey());
    record.setLogRef(job.getLogRef());
    record.setErrorMessage(job.getErrorMessage());
    return record;
  }
}
