"use client";

import Link from "next/link";
import type { ReactNode } from "react";
import { useCallback, useEffect, useMemo, useState } from "react";
import { AlertCircle, ArrowRight, CalendarClock, CheckCircle2, Loader2, PlayCircle, RefreshCw, Search } from "lucide-react";
import type { Project, Requirement, TaskGroup, WideTable } from "@/lib/types";
import type { ScheduleJob } from "@/lib/domain";
import {
  executeTaskGroup,
  fetchProjects,
  fetchRequirementWideTables,
  fetchScheduleJobs,
  fetchTaskGroups,
} from "@/lib/api-client";
import { cn } from "@/lib/utils";

type RunnableTaskGroup = {
  project: Project;
  requirement: Requirement;
  wideTable?: WideTable;
  taskGroup: TaskGroup;
};

const triggerLabel: Record<string, string> = {
  manual: "手动执行",
  cron: "定时调度",
  backfill: "补采",
  resample: "重采样",
  trial: "试跑",
};

const jobStatusLabel: Record<string, string> = {
  queued: "排队中",
  running: "执行中",
  completed: "已完成",
  failed: "失败",
};

const taskGroupStatusLabel: Record<TaskGroup["status"], string> = {
  pending: "待执行",
  running: "执行中",
  completed: "已完成",
  partial: "部分失败",
  invalidated: "已失效",
};

const jobStatusClass: Record<string, string> = {
  queued: "border-slate-200 bg-slate-50 text-slate-700",
  running: "border-blue-200 bg-blue-50 text-blue-700",
  completed: "border-emerald-200 bg-emerald-50 text-emerald-700",
  failed: "border-red-200 bg-red-50 text-red-700",
};

const taskGroupStatusClass: Record<TaskGroup["status"], string> = {
  pending: "border-slate-200 bg-slate-50 text-slate-700",
  running: "border-blue-200 bg-blue-50 text-blue-700",
  completed: "border-emerald-200 bg-emerald-50 text-emerald-700",
  partial: "border-amber-200 bg-amber-50 text-amber-700",
  invalidated: "border-red-200 bg-red-50 text-red-700",
};

export default function SchedulingPage() {
  const [items, setItems] = useState<RunnableTaskGroup[]>([]);
  const [scheduleJobs, setScheduleJobs] = useState<ScheduleJob[]>([]);
  const [selectedTaskGroupId, setSelectedTaskGroupId] = useState("");
  const [query, setQuery] = useState("");
  const [operator, setOperator] = useState("manual");
  const [statusFilter, setStatusFilter] = useState<"all" | TaskGroup["status"]>("all");
  const [loading, setLoading] = useState(false);
  const [executingId, setExecutingId] = useState("");
  const [message, setMessage] = useState<{ type: "info" | "success" | "error"; text: string } | null>(null);

  const loadData = useCallback(async () => {
    setLoading(true);
    try {
      const [projects, jobs] = await Promise.all([
        fetchProjects(),
        fetchScheduleJobs(),
      ]);
      const requirementBundles = await Promise.all(
        projects.map(async (project) => ({
          project,
          data: await fetchRequirementWideTables(project.id).catch(() => ({ requirements: [], wideTables: [] })),
        })),
      );

      const nextItems: RunnableTaskGroup[] = [];
      await Promise.all(
        requirementBundles.flatMap(({ project, data }) =>
          data.requirements.map(async (requirement) => {
            const taskGroups = await fetchTaskGroups(project.id, requirement.id).catch(() => [] as TaskGroup[]);
            for (const taskGroup of taskGroups) {
              nextItems.push({
                project,
                requirement,
                wideTable: data.wideTables.find((wideTable) => wideTable.id === taskGroup.wideTableId),
                taskGroup,
              });
            }
          }),
        ),
      );

      nextItems.sort(compareRunnableTaskGroups);
      setItems(nextItems);
      setScheduleJobs(sortJobs(jobs));
      setSelectedTaskGroupId((current) => current || nextItems[0]?.taskGroup.id || "");
    } catch (error) {
      setMessage({ type: "error", text: formatError(error) || "加载调度数据失败" });
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void loadData();
  }, [loadData]);

  useEffect(() => {
    if (!scheduleJobs.some((job) => job.status === "running" || job.status === "queued")) return;
    const timer = window.setInterval(() => {
      void fetchScheduleJobs().then((jobs) => setScheduleJobs(sortJobs(jobs)));
    }, 5000);
    return () => window.clearInterval(timer);
  }, [scheduleJobs]);

  const filteredItems = useMemo(() => {
    const normalizedQuery = query.trim().toLowerCase();
    return items.filter((item) => {
      if (statusFilter !== "all" && item.taskGroup.status !== statusFilter) return false;
      if (!normalizedQuery) return true;
      return [
        item.project.name,
        item.requirement.title,
        item.wideTable?.name,
        item.taskGroup.id,
        item.taskGroup.businessDate,
        item.taskGroup.businessDateLabel,
      ].some((value) => String(value ?? "").toLowerCase().includes(normalizedQuery));
    });
  }, [items, query, statusFilter]);

  const selectedItem = useMemo(
    () => items.find((item) => item.taskGroup.id === selectedTaskGroupId) ?? filteredItems[0],
    [filteredItems, items, selectedTaskGroupId],
  );

  const selectedJobs = useMemo(
    () => scheduleJobs.filter((job) => job.taskGroupId === selectedItem?.taskGroup.id),
    [scheduleJobs, selectedItem],
  );

  const stats = useMemo(() => {
    const runnable = items.filter((item) => item.taskGroup.status === "pending" || item.taskGroup.status === "partial").length;
    const running = scheduleJobs.filter((job) => job.status === "running" || job.status === "queued").length;
    const failed = scheduleJobs.filter((job) => job.status === "failed").length;
    return { total: items.length, runnable, running, failed };
  }, [items, scheduleJobs]);

  const handleExecuteSelected = async () => {
    if (!selectedItem || executingId) return;
    const taskGroupId = selectedItem.taskGroup.id;
    setExecutingId(taskGroupId);
    setMessage({ type: "info", text: `已提交 ${displayTaskGroupName(selectedItem)}，正在创建执行任务...` });
    setItems((current) =>
      current.map((item) =>
        item.taskGroup.id === taskGroupId
          ? { ...item, taskGroup: { ...item.taskGroup, status: "running", triggeredBy: "manual", updatedAt: new Date().toISOString() } }
          : item,
      ),
    );
    try {
      await executeTaskGroup(taskGroupId, { triggerType: "manual", operator: operator.trim() || "manual" });
      const jobs = await fetchScheduleJobs();
      setScheduleJobs(sortJobs(jobs));
      setMessage({ type: "success", text: "手动执行已触发。执行进度会自动刷新，完成后可从右侧进入监控页查看。" });
      void loadData();
    } catch (error) {
      setMessage({ type: "error", text: `手动执行触发失败：${formatError(error)}` });
      void loadData();
    } finally {
      setExecutingId("");
    }
  };

  return (
    <div className="space-y-5 p-6">
      <header className="flex flex-wrap items-start justify-between gap-4">
        <div>
          <h1 className="flex items-center gap-2 text-xl font-semibold">
            <CalendarClock className="h-5 w-5 text-primary" />
            调度与手动执行
          </h1>
          <p className="mt-1 text-sm text-muted-foreground">
            选择任务组，触发一次真实执行，并在同一页跟踪执行状态与结果入口。
          </p>
        </div>
        <button
          type="button"
          onClick={() => void loadData()}
          disabled={loading}
          className="inline-flex items-center gap-2 rounded-md border px-3 py-2 text-sm hover:bg-muted/40 disabled:cursor-not-allowed disabled:opacity-60"
        >
          <RefreshCw className={cn("h-4 w-4", loading && "animate-spin")} />
          刷新
        </button>
      </header>

      <section className="grid gap-3 md:grid-cols-4">
        <Metric label="任务组" value={stats.total} />
        <Metric label="可手动执行" value={stats.runnable} />
        <Metric label="执行中" value={stats.running} />
        <Metric label="失败记录" value={stats.failed} tone={stats.failed > 0 ? "danger" : "default"} />
      </section>

      {message ? (
        <div
          className={cn(
            "flex items-start gap-2 rounded-md border px-3 py-2 text-sm",
            message.type === "success" && "border-emerald-200 bg-emerald-50 text-emerald-800",
            message.type === "error" && "border-red-200 bg-red-50 text-red-800",
            message.type === "info" && "border-blue-200 bg-blue-50 text-blue-800",
          )}
        >
          {message.type === "success" ? <CheckCircle2 className="mt-0.5 h-4 w-4" /> : <AlertCircle className="mt-0.5 h-4 w-4" />}
          <span>{message.text}</span>
        </div>
      ) : null}

      <main className="grid gap-5 xl:grid-cols-[minmax(0,1.1fr)_minmax(360px,0.9fr)]">
        <section className="space-y-3">
          <div className="flex flex-wrap items-center gap-3">
            <div className="relative min-w-[240px] flex-1">
              <Search className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-muted-foreground" />
              <input
                value={query}
                onChange={(event) => setQuery(event.target.value)}
                placeholder="搜索项目、需求、宽表、任务组"
                className="w-full rounded-md border bg-background py-2 pl-9 pr-3 text-sm outline-none focus:border-primary"
              />
            </div>
            <select
              value={statusFilter}
              onChange={(event) => setStatusFilter(event.target.value as typeof statusFilter)}
              className="rounded-md border bg-background px-3 py-2 text-sm"
            >
              <option value="all">全部状态</option>
              <option value="pending">待执行</option>
              <option value="running">执行中</option>
              <option value="completed">已完成</option>
              <option value="partial">部分失败</option>
              <option value="invalidated">已失效</option>
            </select>
          </div>

          <div className="overflow-hidden rounded-lg border bg-background">
            <div className="grid grid-cols-[minmax(260px,1fr)_120px_120px_90px] border-b bg-muted/30 px-3 py-2 text-xs font-medium text-muted-foreground">
              <span>任务组</span>
              <span>业务日期</span>
              <span>状态</span>
              <span className="text-right">任务数</span>
            </div>
            <div className="max-h-[520px] overflow-y-auto divide-y">
              {filteredItems.map((item) => {
                const selected = item.taskGroup.id === selectedItem?.taskGroup.id;
                return (
                  <button
                    key={item.taskGroup.id}
                    type="button"
                    onClick={() => setSelectedTaskGroupId(item.taskGroup.id)}
                    className={cn(
                      "grid w-full grid-cols-[minmax(260px,1fr)_120px_120px_90px] items-center px-3 py-3 text-left text-sm hover:bg-muted/25",
                      selected && "bg-primary/5",
                    )}
                  >
                    <span className="min-w-0">
                      <span className="block truncate font-medium">{displayTaskGroupName(item)}</span>
                      <span className="mt-0.5 block truncate text-xs text-muted-foreground">
                        {item.project.name} / {item.requirement.title}
                      </span>
                    </span>
                    <span className="text-xs text-muted-foreground">{item.taskGroup.businessDate || "-"}</span>
                    <span>
                      <StatusPill className={taskGroupStatusClass[item.taskGroup.status]}>
                        {taskGroupStatusLabel[item.taskGroup.status]}
                      </StatusPill>
                    </span>
                    <span className="text-right text-xs text-muted-foreground">{item.taskGroup.totalTasks}</span>
                  </button>
                );
              })}
              {filteredItems.length === 0 ? (
                <div className="px-3 py-10 text-center text-sm text-muted-foreground">
                  {loading ? "正在加载任务组..." : "没有匹配的任务组"}
                </div>
              ) : null}
            </div>
          </div>
        </section>

        <aside className="space-y-4">
          <section className="rounded-lg border bg-background p-4">
            <div className="flex items-start justify-between gap-3">
              <div className="min-w-0">
                <h2 className="truncate text-base font-semibold">
                  {selectedItem ? displayTaskGroupName(selectedItem) : "请选择任务组"}
                </h2>
                <p className="mt-1 text-xs text-muted-foreground">
                  {selectedItem ? `${selectedItem.project.name} / ${selectedItem.requirement.title}` : "从左侧列表选择一个任务组后执行"}
                </p>
              </div>
              {selectedItem ? (
                <StatusPill className={taskGroupStatusClass[selectedItem.taskGroup.status]}>
                  {taskGroupStatusLabel[selectedItem.taskGroup.status]}
                </StatusPill>
              ) : null}
            </div>

            {selectedItem ? (
              <>
                <div className="mt-4 grid grid-cols-2 gap-3 text-sm">
                  <Info label="宽表" value={selectedItem.wideTable?.name ?? selectedItem.taskGroup.wideTableId} />
                  <Info label="业务日期" value={selectedItem.taskGroup.businessDate || "-"} />
                  <Info label="触发来源" value={triggerLabel[selectedItem.taskGroup.triggeredBy] ?? selectedItem.taskGroup.triggeredBy} />
                  <Info label="进度" value={`${selectedItem.taskGroup.completedTasks}/${selectedItem.taskGroup.totalTasks}`} />
                </div>
                <label className="mt-4 block text-xs font-medium text-muted-foreground" htmlFor="operator">
                  执行人
                </label>
                <input
                  id="operator"
                  value={operator}
                  onChange={(event) => setOperator(event.target.value)}
                  className="mt-1 w-full rounded-md border bg-background px-3 py-2 text-sm outline-none focus:border-primary"
                />
                <div className="mt-4 flex flex-wrap gap-2">
                  <button
                    type="button"
                    onClick={() => void handleExecuteSelected()}
                    disabled={Boolean(executingId) || selectedItem.taskGroup.status === "running"}
                    className="inline-flex items-center gap-2 rounded-md bg-primary px-3 py-2 text-sm text-primary-foreground hover:opacity-90 disabled:cursor-not-allowed disabled:opacity-60"
                  >
                    {executingId === selectedItem.taskGroup.id ? <Loader2 className="h-4 w-4 animate-spin" /> : <PlayCircle className="h-4 w-4" />}
                    {selectedItem.taskGroup.status === "completed" ? "重新执行任务组" : "手动执行任务组"}
                  </button>
                  <Link
                    href={buildMonitoringUrl(selectedItem, selectedJobs[0])}
                    className="inline-flex items-center gap-2 rounded-md border px-3 py-2 text-sm hover:bg-muted/40"
                  >
                    查看监控
                    <ArrowRight className="h-4 w-4" />
                  </Link>
                </div>
              </>
            ) : null}
          </section>

          <section className="rounded-lg border bg-background p-4">
            <div className="flex items-center justify-between">
              <h2 className="text-base font-semibold">执行记录</h2>
              <span className="text-xs text-muted-foreground">{selectedJobs.length} 条</span>
            </div>
            <div className="mt-3 space-y-2">
              {(selectedJobs.length > 0 ? selectedJobs : scheduleJobs.slice(0, 8)).map((job) => {
                const item = items.find((candidate) => candidate.taskGroup.id === job.taskGroupId);
                return (
                  <div key={job.id} className="rounded-md border px-3 py-2 text-sm">
                    <div className="flex items-start justify-between gap-3">
                      <div className="min-w-0">
                        <div className="truncate font-medium">{item ? displayTaskGroupName(item) : job.taskGroupId}</div>
                        <div className="mt-0.5 text-xs text-muted-foreground">
                          {triggerLabel[job.triggerType] ?? job.triggerType} / {formatTime(job.startedAt)}
                        </div>
                      </div>
                      <StatusPill className={jobStatusClass[job.status] ?? jobStatusClass.queued}>
                        {jobStatusLabel[job.status] ?? job.status}
                      </StatusPill>
                    </div>
                    <div className="mt-2 flex items-center justify-between text-xs text-muted-foreground">
                      <span className="font-mono">{job.id.slice(0, 8)}</span>
                      {item ? (
                        <Link href={buildMonitoringUrl(item, job)} className="text-primary hover:underline">
                          结果
                        </Link>
                      ) : null}
                    </div>
                  </div>
                );
              })}
              {scheduleJobs.length === 0 ? (
                <div className="rounded-md border border-dashed px-3 py-8 text-center text-sm text-muted-foreground">
                  暂无执行记录
                </div>
              ) : null}
            </div>
          </section>
        </aside>
      </main>
    </div>
  );
}

function Metric({ label, value, tone = "default" }: { label: string; value: number; tone?: "default" | "danger" }) {
  return (
    <div className="rounded-lg border bg-background px-4 py-3">
      <div className="text-xs text-muted-foreground">{label}</div>
      <div className={cn("mt-1 text-2xl font-semibold", tone === "danger" && "text-red-600")}>{value}</div>
    </div>
  );
}

function Info({ label, value }: { label: string; value: string }) {
  return (
    <div className="min-w-0">
      <div className="text-xs text-muted-foreground">{label}</div>
      <div className="mt-1 truncate font-medium">{value}</div>
    </div>
  );
}

function StatusPill({ className, children }: { className: string; children: ReactNode }) {
  return <span className={cn("inline-flex rounded-full border px-2 py-0.5 text-xs", className)}>{children}</span>;
}

function displayTaskGroupName(item: RunnableTaskGroup): string {
  return item.taskGroup.businessDateLabel || item.taskGroup.partitionLabel || item.taskGroup.businessDate || item.taskGroup.id;
}

function compareRunnableTaskGroups(left: RunnableTaskGroup, right: RunnableTaskGroup): number {
  const leftTime = Date.parse(left.taskGroup.updatedAt || left.taskGroup.createdAt || "");
  const rightTime = Date.parse(right.taskGroup.updatedAt || right.taskGroup.createdAt || "");
  return (Number.isFinite(rightTime) ? rightTime : 0) - (Number.isFinite(leftTime) ? leftTime : 0);
}

function sortJobs(jobs: ScheduleJob[]): ScheduleJob[] {
  return [...jobs].sort((left, right) => {
    const leftTime = Date.parse(left.startedAt || "");
    const rightTime = Date.parse(right.startedAt || "");
    return (Number.isFinite(rightTime) ? rightTime : 0) - (Number.isFinite(leftTime) ? leftTime : 0);
  });
}

function buildMonitoringUrl(item: RunnableTaskGroup, job?: ScheduleJob): string {
  const params = new URLSearchParams({
    taskGroupId: item.taskGroup.id,
    projectId: item.project.id,
    requirementId: item.requirement.id,
  });
  if (job?.id) {
    params.set("jobId", job.id);
  }
  return `/ops-monitoring?${params.toString()}`;
}

function formatTime(value?: string): string {
  if (!value) return "-";
  return value.replace("T", " ").replace("Z", "");
}

function formatError(error: unknown): string {
  if (error instanceof Error) return error.message;
  return String(error ?? "未知错误");
}
