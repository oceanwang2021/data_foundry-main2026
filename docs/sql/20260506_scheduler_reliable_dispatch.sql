-- Reliable lightweight scheduler migration.
-- Execute this manually against `data_foundry_scheduler`.

ALTER TABLE schedule_jobs
  ADD COLUMN planned_at VARCHAR(64) NULL AFTER operator,
  ADD COLUMN retry_count INT NOT NULL DEFAULT 0 AFTER planned_at,
  ADD COLUMN max_retries INT NOT NULL DEFAULT 3 AFTER retry_count,
  ADD COLUMN next_retry_at VARCHAR(64) NULL AFTER max_retries,
  ADD COLUMN idempotency_key VARCHAR(128) NULL AFTER next_retry_at,
  ADD COLUMN error_message TEXT NULL AFTER log_ref,
  ADD COLUMN updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP AFTER created_at;

UPDATE schedule_jobs
SET planned_at = COALESCE(planned_at, started_at),
    next_retry_at = COALESCE(next_retry_at, planned_at, started_at)
WHERE planned_at IS NULL OR next_retry_at IS NULL;

CREATE INDEX idx_schedule_jobs_dispatch
  ON schedule_jobs (status, next_retry_at, planned_at, created_at);

CREATE INDEX idx_schedule_jobs_idempotency
  ON schedule_jobs (idempotency_key);

