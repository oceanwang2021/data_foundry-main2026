"use client";

import { useEffect, useState } from "react";
import { useParams, useSearchParams } from "next/navigation";
import type { Project, Requirement, WideTable, WideTableRecord, TaskGroup, FetchTask } from "@/lib/types";
import type { AcceptanceTicket, ScheduleJob } from "@/lib/domain";
import { loadRequirementCoreData, loadRequirementSupplementData } from "@/lib/api-client";
import ProjectRequirementDetailPanel from "@/components/ProjectRequirementDetailPanel";

export default function ProjectRequirementDetailPage() {
  const params = useParams<{ id: string; reqId: string }>();
  const searchParams = useSearchParams();
  const id = params?.id ?? "";
  const reqId = params?.reqId ?? "";
  const requestedTab = searchParams?.get("tab") ?? undefined;
  const requestedGuide = searchParams?.get("guide") ?? undefined;
  const viewMode = searchParams?.get("view") ?? undefined;
  const navSource = searchParams?.get("nav") ?? undefined;

  const [project, setProject] = useState<Project | null>(null);
  const [requirements, setRequirements] = useState<Requirement[]>([]);
  const [wideTables, setWideTables] = useState<WideTable[]>([]);
  const [wideTableRecords, setWideTableRecords] = useState<WideTableRecord[]>([]);
  const [taskGroups, setTaskGroups] = useState<TaskGroup[]>([]);
  const [fetchTasks, setFetchTasks] = useState<FetchTask[]>([]);
  const [acceptanceTickets, setAcceptanceTickets] = useState<AcceptanceTicket[]>([]);
  const [scheduleJobs, setScheduleJobs] = useState<ScheduleJob[]>([]);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    if (!id || !reqId) {
      setProject(null);
      setLoading(false);
      return;
    }

    let cancelled = false;

    loadRequirementCoreData(id, reqId)
      .then((data) => {
        if (cancelled) return;
        setProject(data.project);
        setRequirements(data.requirements);
        setWideTables(data.wideTables);
        setWideTableRecords([]);
        setTaskGroups([]);
        setFetchTasks([]);
        setAcceptanceTickets([]);
        setScheduleJobs([]);
        setLoading(false);

        void loadRequirementSupplementData(id, reqId, data.wideTables)
          .then((supplementData) => {
            if (cancelled) return;
            setWideTableRecords(supplementData.wideTableRecords);
            setTaskGroups(supplementData.taskGroups);
            setFetchTasks(supplementData.fetchTasks);
            setAcceptanceTickets(supplementData.acceptanceTickets);
            setScheduleJobs(supplementData.scheduleJobs);
          })
          .catch(() => {});
      })
      .catch(() => {
        if (cancelled) return;
        setProject(null);
        setLoading(false);
      });
    
    return () => {
      cancelled = true;
    };
  }, [id, reqId]);

  if (loading) {
    return (
      <div className="p-8">
        <div className="text-sm text-muted-foreground">正在加载需求数据...</div>
      </div>
    );
  }

  if (!project) {
    return (
      <div className="p-8">
        <div className="text-sm text-muted-foreground">未找到该项目。</div>
      </div>
    );
  }

  return (
    <ProjectRequirementDetailPanel
      project={project}
      requirementId={reqId}
      requestedTab={requestedTab}
      requestedGuide={requestedGuide}
      navSource={
        navSource === "projects"
          ? "projects"
          : navSource === "requirements"
          ? "requirements"
          : navSource === "tasks"
          ? "tasks"
          : navSource === "acceptance"
          ? "acceptance"
          : undefined
      }
      viewMode={
        viewMode === "requirement"
          ? "requirement"
          : viewMode === "acceptance"
          ? "acceptance"
          : viewMode === "tasks"
          ? "tasks"
          : undefined
      }
      initialRequirements={requirements}
      wideTables={wideTables}
      wideTableRecords={wideTableRecords}
      taskGroups={taskGroups}
      fetchTasks={fetchTasks}
      acceptanceTickets={acceptanceTickets}
      scheduleJobs={scheduleJobs}
    />
  );
}
