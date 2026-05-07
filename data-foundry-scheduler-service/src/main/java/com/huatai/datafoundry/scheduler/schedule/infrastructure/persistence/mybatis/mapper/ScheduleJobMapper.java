package com.huatai.datafoundry.scheduler.schedule.infrastructure.persistence.mybatis.mapper;

import com.huatai.datafoundry.scheduler.schedule.infrastructure.persistence.mybatis.record.ScheduleJobRecord;
import java.util.List;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface ScheduleJobMapper {
  @Select({
      "<script>",
      "select id, task_group_id, task_id, trigger_type, status, started_at, ended_at, operator,",
      "planned_at, retry_count, max_retries, next_retry_at, idempotency_key, log_ref, error_message",
      "from schedule_jobs",
      "<where>",
      "<if test='triggerType != null and triggerType != \"\"'> and trigger_type = #{triggerType}</if>",
      "<if test='status != null and status != \"\"'> and status = #{status}</if>",
      "</where>",
      "order by created_at desc",
      "</script>"
  })
  List<ScheduleJobRecord> list(@Param("triggerType") String triggerType, @Param("status") String status);

  @Select(
      "select id, task_group_id, task_id, trigger_type, status, started_at, ended_at, operator, "
          + "planned_at, retry_count, max_retries, next_retry_at, idempotency_key, log_ref, error_message "
          + "from schedule_jobs where id = #{id}")
  ScheduleJobRecord get(@Param("id") String id);

  @Select(
      "select id, task_group_id, task_id, trigger_type, status, started_at, ended_at, operator, "
          + "planned_at, retry_count, max_retries, next_retry_at, idempotency_key, log_ref, error_message "
          + "from schedule_jobs "
          + "where status = 'pending' "
          + "and coalesce(next_retry_at, planned_at) <= #{now} "
          + "order by coalesce(next_retry_at, planned_at) asc, created_at asc "
          + "limit #{limit}")
  List<ScheduleJobRecord> listDispatchable(@Param("now") String now, @Param("limit") int limit);

  @Insert(
      "insert into schedule_jobs (id, task_group_id, task_id, trigger_type, status, started_at, operator, "
          + "planned_at, retry_count, max_retries, next_retry_at, idempotency_key, log_ref, error_message) "
          + "values (#{id}, #{taskGroupId}, #{taskId}, #{triggerType}, #{status}, #{startedAt}, #{operator}, "
          + "#{plannedAt}, #{retryCount}, #{maxRetries}, #{nextRetryAt}, #{idempotencyKey}, #{logRef}, #{errorMessage})")
  int insert(ScheduleJobRecord record);

  @Update("update schedule_jobs set status = 'running', started_at = #{startedAt}, error_message = null where id = #{id} and status = 'pending'")
  int markRunning(@Param("id") String id, @Param("startedAt") String startedAt);

  @Update("update schedule_jobs set status = #{status}, ended_at = #{endedAt}, log_ref = #{logRef} where id = #{id}")
  int updateStatus(@Param("id") String id, @Param("status") String status, @Param("endedAt") String endedAt, @Param("logRef") String logRef);

  @Update("update schedule_jobs set status = 'completed', ended_at = #{endedAt}, log_ref = #{logRef}, error_message = null where id = #{id}")
  int complete(@Param("id") String id, @Param("endedAt") String endedAt, @Param("logRef") String logRef);

  @Update("update schedule_jobs set status = 'failed', ended_at = #{endedAt}, log_ref = #{logRef}, error_message = #{errorMessage} where id = #{id}")
  int fail(@Param("id") String id, @Param("endedAt") String endedAt, @Param("logRef") String logRef, @Param("errorMessage") String errorMessage);

  @Update("update schedule_jobs set status = 'pending', retry_count = #{retryCount}, next_retry_at = #{nextRetryAt}, error_message = #{errorMessage} where id = #{id}")
  int rescheduleRetry(@Param("id") String id, @Param("retryCount") int retryCount, @Param("nextRetryAt") String nextRetryAt, @Param("errorMessage") String errorMessage);
}
