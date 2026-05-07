"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import { useSearchParams } from "next/navigation";
import { Activity, AlertCircle, CheckCircle2, RefreshCw, Search } from "lucide-react";
import type { ScheduleJob } from "@/lib/domain";
import type { FetchTask, Project, Requirement, TaskGroup, WideTable, WideTableRecord } from "@/lib/types";
import {
  fetchFetchTasks,
  fetchProjects,
  fetchRequirementWideTables,
  fetchScheduleJobs,
  fetchTaskGroups,
  fetchWideTableRows,
} from "@/lib/api-client";
import { cn } from "@/lib/utils";

type MonitorItem = {
  project: Project;
  requirement: Requirement;
  wideTable?: WideTable;
  taskGroup: TaskGroup;
  fetchTasks: FetchTask[];
  wideTableRecords: WideTableRecord[];
  jobs: ScheduleJob[];
};

type AgentResult = {
  rowId: number;
  finalReport: string;
  rawResult: string;
  searchResults: Array<Record<string, unknown>>;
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

const triggerLabel: Record<string, string> = {
  manual: "手动",
  cron: "定时",
  schedule: "定时",
  backfill: "补采",
  resample: "重采",
  trial: "试跑",
};

const statusClass: Record<string, string> = {
  pending: "border-slate-200 bg-slate-50 text-slate-700",
  queued: "border-slate-200 bg-slate-50 text-slate-700",
  running: "border-blue-200 bg-blue-50 text-blue-700",
  completed: "border-emerald-200 bg-emerald-50 text-emerald-700",
  failed: "border-red-200 bg-red-50 text-red-700",
  partial: "border-amber-200 bg-amber-50 text-amber-700",
  invalidated: "border-red-200 bg-red-50 text-red-700",
};

export default function OpsMonitoringPage() {
  const searchParams = useSearchParams();
  const [items, setItems] = useState<MonitorItem[]>([]);
  const [scheduleJobs, setScheduleJobs] = useState<ScheduleJob[]>([]);
  const [selectedTaskGroupId, setSelectedTaskGroupId] = useState("");
  const [selectedJobId, setSelectedJobId] = useState("");
  const [query, setQuery] = useState("");
  const [loading, setLoading] = useState(false);
  const [message, setMessage] = useState("");

  const requestedTaskGroupId = searchParams.get("taskGroupId") ?? "";
  const requestedJobId = searchParams.get("jobId") ?? "";

  const loadData = useCallback(async () => {
    setLoading(true);
    try {
      const [projects, jobs] = await Promise.all([
        fetchProjects(),
        fetchScheduleJobs(),
      ]);

      const monitorItems: MonitorItem[] = [];
      await Promise.all(projects.map(async (project) => {
        const reqData = await fetchRequirementWideTables(project.id).catch(() => ({ requirements: [], wideTables: [] }));
        await Promise.all(reqData.requirements.map(async (requirement) => {
          const [taskGroups, fetchTasks] = await Promise.all([
            fetchTaskGroups(project.id, requirement.id).catch(() => [] as TaskGroup[]),
            fetchFetchTasks(project.id, requirement.id).catch(() => [] as FetchTask[]),
          ]);
          const requirementWideTables = reqData.wideTables.filter((wideTable) => wideTable.requirementId === requirement.id);
          const rowsByWideTable = new Map<string, WideTableRecord[]>();
          await Promise.all(requirementWideTables.map(async (wideTable) => {
            rowsByWideTable.set(wideTable.id, await fetchWideTableRows(wideTable.id, wideTable).catch(() => [] as WideTableRecord[]));
          }));

          for (const taskGroup of taskGroups) {
            const wideTable = requirementWideTables.find((candidate) => candidate.id === taskGroup.wideTableId);
            monitorItems.push({
              project,
              requirement,
              wideTable,
              taskGroup,
              fetchTasks: fetchTasks.filter((task) => task.taskGroupId === taskGroup.id),
              wideTableRecords: rowsByWideTable.get(taskGroup.wideTableId) ?? [],
              jobs: jobs.filter((job) => job.taskGroupId === taskGroup.id),
            });
          }
        }));
      }));

      monitorItems.sort(compareMonitorItems);
      setItems(monitorItems);
      setScheduleJobs(sortJobs(jobs));
      setSelectedTaskGroupId((current) => requestedTaskGroupId || current || monitorItems[0]?.taskGroup.id || "");
      setSelectedJobId((current) => requestedJobId || current);
      setMessage("");
    } catch (error) {
      setMessage(formatError(error) || "加载监控数据失败");
    } finally {
      setLoading(false);
    }
  }, [requestedJobId, requestedTaskGroupId]);

  useEffect(() => {
    void loadData();
  }, [loadData]);

  useEffect(() => {
    if (requestedTaskGroupId) {
      setSelectedTaskGroupId(requestedTaskGroupId);
    }
    if (requestedJobId) {
      setSelectedJobId(requestedJobId);
    }
  }, [requestedJobId, requestedTaskGroupId]);

  useEffect(() => {
    const hasLiveJob = scheduleJobs.some((job) => job.status === "queued" || job.status === "running");
    if (!hasLiveJob) return;
    const timer = window.setInterval(() => {
      void loadData();
    }, 4000);
    return () => window.clearInterval(timer);
  }, [loadData, scheduleJobs]);

  const filteredItems = useMemo(() => {
    const normalizedQuery = query.trim().toLowerCase();
    if (!normalizedQuery) return items;
    return items.filter((item) =>
      [
        item.project.name,
        item.requirement.title,
        item.wideTable?.name,
        item.taskGroup.id,
        item.taskGroup.businessDate,
        item.taskGroup.businessDateLabel,
      ].some((value) => String(value ?? "").toLowerCase().includes(normalizedQuery)),
    );
  }, [items, query]);

  const selectedItem = useMemo(
    () => items.find((item) => item.taskGroup.id === selectedTaskGroupId) ?? filteredItems[0],
    [filteredItems, items, selectedTaskGroupId],
  );

  const selectedJobs = useMemo(
    () => sortJobs(selectedItem?.jobs ?? []),
    [selectedItem],
  );

  const selectedJob = useMemo(
    () => selectedJobs.find((job) => job.id === selectedJobId) ?? selectedJobs[0],
    [selectedJobId, selectedJobs],
  );

  const agentResults = useMemo(
    () => selectedItem ? extractAgentResults(selectedItem) : [],
    [selectedItem],
  );

  const stats = useMemo(() => ({
    total: items.length,
    running: items.filter((item) => item.taskGroup.status === "running").length,
    failed: items.filter((item) => item.taskGroup.status === "partial" || item.jobs.some((job) => job.status === "failed")).length,
    jobs: scheduleJobs.length,
  }), [items, scheduleJobs]);

  return (
    <div className="space-y-5 p-6">
      <header className="flex flex-wrap items-start justify-between gap-4">
        <div>
          <h1 className="flex items-center gap-2 text-xl font-semibold">
            <Activity className="h-5 w-5 text-primary" />
            运行监控
          </h1>
          <p className="mt-1 text-sm text-muted-foreground">
            跟踪任务组、调度记录、Agent 执行状态，并查看已回写的原始结果。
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
        <Metric label="执行中" value={stats.running} />
        <Metric label="异常" value={stats.failed} tone={stats.failed > 0 ? "danger" : "default"} />
        <Metric label="调度记录" value={stats.jobs} />
      </section>

      {message ? (
        <div className="flex items-start gap-2 rounded-md border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-800">
          <AlertCircle className="mt-0.5 h-4 w-4" />
          <span>{message}</span>
        </div>
      ) : null}

      <main className="grid gap-5 xl:grid-cols-[minmax(0,1fr)_minmax(420px,0.9fr)]">
        <section className="space-y-3">
          <div className="relative">
            <Search className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-muted-foreground" />
            <input
              value={query}
              onChange={(event) => setQuery(event.target.value)}
              placeholder="搜索项目、需求、宽表、任务组"
              className="w-full rounded-md border bg-background py-2 pl-9 pr-3 text-sm outline-none focus:border-primary"
            />
          </div>

          <div className="overflow-hidden rounded-lg border bg-background">
            <div className="grid grid-cols-[minmax(260px,1fr)_120px_120px_100px] border-b bg-muted/30 px-3 py-2 text-xs font-medium text-muted-foreground">
              <span>任务组</span>
              <span>任务状态</span>
              <span>最近调度</span>
              <span className="text-right">进度</span>
            </div>
            <div className="max-h-[560px] overflow-y-auto divide-y">
              {filteredItems.map((item) => {
                const selected = item.taskGroup.id === selectedItem?.taskGroup.id;
                const latestJob = sortJobs(item.jobs)[0];
                return (
                  <button
                    key={item.taskGroup.id}
                    type="button"
                    onClick={() => {
                      setSelectedTaskGroupId(item.taskGroup.id);
                      setSelectedJobId(latestJob?.id ?? "");
                    }}
                    className={cn(
                      "grid w-full grid-cols-[minmax(260px,1fr)_120px_120px_100px] items-center px-3 py-3 text-left text-sm hover:bg-muted/25",
                      selected && "bg-primary/5",
                    )}
                  >
                    <span className="min-w-0">
                      <span className="block truncate font-medium">{displayTaskGroupName(item)}</span>
                      <span className="mt-0.5 block truncate text-xs text-muted-foreground">
                        {item.project.name} / {item.requirement.title}
                      </span>
                    </span>
                    <span><StatusPill status={item.taskGroup.status}>{taskGroupStatusLabel[item.taskGroup.status]}</StatusPill></span>
                    <span className="text-xs text-muted-foreground">{latestJob ? jobStatusLabel[latestJob.status] ?? latestJob.status : "-"}</span>
                    <span className="text-right text-xs text-muted-foreground">{item.taskGroup.completedTasks}/{item.taskGroup.totalTasks}</span>
                  </button>
                );
              })}
              {filteredItems.length === 0 ? (
                <div className="px-3 py-10 text-center text-sm text-muted-foreground">
                  {loading ? "正在加载监控数据..." : "暂无可监控任务组"}
                </div>
              ) : null}
            </div>
          </div>
        </section>

        <aside className="space-y-4">
          <section className="rounded-lg border bg-background p-4">
            <div className="flex items-start justify-between gap-3">
              <div className="min-w-0">
                <h2 className="truncate text-base font-semibold">{selectedItem ? displayTaskGroupName(selectedItem) : "未选择任务组"}</h2>
                <p className="mt-1 text-xs text-muted-foreground">
                  {selectedItem ? `${selectedItem.project.name} / ${selectedItem.requirement.title}` : "请选择左侧任务组"}
                </p>
              </div>
              {selectedItem ? <StatusPill status={selectedItem.taskGroup.status}>{taskGroupStatusLabel[selectedItem.taskGroup.status]}</StatusPill> : null}
            </div>

            {selectedItem ? (
              <div className="mt-4 grid grid-cols-2 gap-3 text-sm">
                <Info label="宽表" value={selectedItem.wideTable?.name ?? selectedItem.taskGroup.wideTableId} />
                <Info label="业务日期" value={selectedItem.taskGroup.businessDate || "-"} />
                <Info label="任务进度" value={`${selectedItem.taskGroup.completedTasks}/${selectedItem.taskGroup.totalTasks}`} />
                <Info label="任务数" value={String(selectedItem.fetchTasks.length || selectedItem.taskGroup.totalTasks)} />
                <Info label="调度状态" value={selectedJob ? (jobStatusLabel[selectedJob.status] ?? selectedJob.status) : "暂无调度记录"} />
                <Info label="触发来源" value={selectedJob ? (triggerLabel[selectedJob.triggerType] ?? selectedJob.triggerType) : (triggerLabel[selectedItem.taskGroup.triggeredBy] ?? selectedItem.taskGroup.triggeredBy)} />
                <Info label="执行人" value={selectedJob?.operator ?? "-"} />
                <Info label="开始时间" value={formatTime(selectedJob?.startedAt)} />
                <Info label="结束时间" value={formatTime(selectedJob?.endedAt)} />
                <Info label="调度ID" value={selectedJob?.id ? selectedJob.id.slice(0, 12) : "-"} />
              </div>
            ) : null}
          </section>

          <section className="rounded-lg border bg-background p-4">
            <div className="flex items-center justify-between">
              <h2 className="text-base font-semibold">调度记录</h2>
              <span className="text-xs text-muted-foreground">{selectedJobs.length} 条</span>
            </div>
            <div className="mt-3 space-y-2">
              {selectedJobs.map((job) => (
                <button
                  key={job.id}
                  type="button"
                  onClick={() => setSelectedJobId(job.id)}
                  className={cn(
                    "w-full rounded-md border px-3 py-2 text-left text-sm hover:bg-muted/25",
                    selectedJob?.id === job.id && "border-primary bg-primary/5",
                  )}
                >
                  <div className="flex items-start justify-between gap-3">
                    <div className="min-w-0">
                      <div className="truncate font-medium">{job.id}</div>
                      <div className="mt-0.5 text-xs text-muted-foreground">
                        {triggerLabel[job.triggerType] ?? job.triggerType} / {formatTime(job.startedAt)}
                      </div>
                    </div>
                    <StatusPill status={job.status}>{jobStatusLabel[job.status] ?? job.status}</StatusPill>
                  </div>
                </button>
              ))}
              {selectedJobs.length === 0 ? (
                <div className="rounded-md border border-dashed px-3 py-8 text-center text-sm text-muted-foreground">
                  暂无调度记录。触发任务后会在这里显示 queued/running/completed/failed。
                </div>
              ) : null}
            </div>
          </section>

          <section className="rounded-lg border bg-background p-4">
            <div className="flex items-center justify-between">
              <h2 className="text-base font-semibold">执行结果</h2>
              {agentResults.length > 0 ? <CheckCircle2 className="h-4 w-4 text-emerald-600" /> : null}
            </div>
            <div className="mt-3 space-y-3">
              {agentResults.length > 0 ? (
                agentResults.map((result) => (
                  <div key={result.rowId} className="rounded-md border bg-muted/10 p-3">
                    <div className="mb-2 text-xs font-medium text-muted-foreground">ROW_ID {result.rowId}</div>
                    {result.finalReport ? (
                      <pre className="max-h-64 overflow-auto whitespace-pre-wrap rounded border bg-background p-3 text-xs">{result.finalReport}</pre>
                    ) : null}
                    {result.rawResult ? (
                      <details className="mt-2">
                        <summary className="cursor-pointer text-xs text-primary">查看 Agent 原始返回</summary>
                        <pre className="mt-2 max-h-64 overflow-auto whitespace-pre-wrap rounded border bg-background p-3 text-xs">{result.rawResult}</pre>
                      </details>
                    ) : null}
                    {result.searchResults.length > 0 ? (
                      <details className="mt-2">
                        <summary className="cursor-pointer text-xs text-primary">查看搜索结果 JSON</summary>
                        <pre className="mt-2 max-h-64 overflow-auto whitespace-pre-wrap rounded border bg-background p-3 text-xs">{JSON.stringify(result.searchResults, null, 2)}</pre>
                      </details>
                    ) : null}
                  </div>
                ))
              ) : (
                <div className="rounded-md border border-dashed px-3 py-8 text-center text-sm text-muted-foreground">
                  {selectedJob?.status === "running" || selectedJob?.status === "queued"
                    ? "任务已触发，正在等待 Agent 执行和结果回写。"
                    : "暂无 Agent 原始结果。任务完成后会展示 final_report / raw_result。"}
                </div>
              )}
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
      <div className="mt-1 truncate font-medium" title={value}>{value}</div>
    </div>
  );
}

function StatusPill({ status, children }: { status: string; children: string }) {
  return <span className={cn("inline-flex rounded-full border px-2 py-0.5 text-xs", statusClass[status] ?? statusClass.pending)}>{children}</span>;
}

function displayTaskGroupName(item: MonitorItem): string {
  return item.taskGroup.businessDateLabel || item.taskGroup.partitionLabel || item.taskGroup.businessDate || item.taskGroup.id;
}

function compareMonitorItems(left: MonitorItem, right: MonitorItem): number {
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

function extractAgentResults(item: MonitorItem): AgentResult[] {
  const taskRowIds = new Set(item.fetchTasks.map((task) => Number(task.rowId)).filter(Number.isFinite));
  const scopedRecords = item.wideTableRecords.filter((record) => {
    if (record.wideTableId !== item.taskGroup.wideTableId) return false;
    if (taskRowIds.size === 0) return true;
    return taskRowIds.has(Number(record.ROW_ID ?? record.id));
  });

  return scopedRecords
    .map((record) => {
      const finalReport = asDisplayString(record._metadata?.agentFinalReport ?? record.agent_final_report);
      const rawResult = asDisplayString(record.agent_raw_result ?? record.raw_result);
      const searchResults = Array.isArray(record._metadata?.agentSearchResults)
        ? record._metadata?.agentSearchResults ?? []
        : Array.isArray(record.agent_search_results)
          ? record.agent_search_results
          : [];
      return {
        rowId: Number(record.ROW_ID ?? record.id),
        finalReport,
        rawResult,
        searchResults,
      };
    })
    .filter((result) => result.finalReport || result.rawResult || result.searchResults.length > 0);
}

function asDisplayString(value: unknown): string {
  if (value == null) return "";
  if (typeof value === "string") return value;
  try {
    return JSON.stringify(value, null, 2);
  } catch {
    return String(value);
  }
}

function formatTime(value?: string): string {
  if (!value) return "-";
  return value.replace("T", " ").replace("Z", "");
}

function formatError(error: unknown): string {
  if (error instanceof Error) return error.message;
  return String(error ?? "未知错误");
}
