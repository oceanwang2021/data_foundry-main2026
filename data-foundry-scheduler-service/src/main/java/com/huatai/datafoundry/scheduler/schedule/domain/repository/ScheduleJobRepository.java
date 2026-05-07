package com.huatai.datafoundry.scheduler.schedule.domain.repository;

import com.huatai.datafoundry.scheduler.schedule.domain.model.ScheduleJob;
import java.util.List;

public interface ScheduleJobRepository {
  List<ScheduleJob> list(String triggerType, String status);

  List<ScheduleJob> listDispatchable(String now, int limit);

  ScheduleJob get(String jobId);

  int insert(ScheduleJob scheduleJob);

  int markRunning(String jobId, String startedAt);

  int updateStatus(String jobId, String status, String endedAt, String logRef);

  int complete(String jobId, String endedAt, String logRef);

  int fail(String jobId, String endedAt, String logRef, String errorMessage);

  int rescheduleRetry(String jobId, int retryCount, String nextRetryAt, String errorMessage);
}
