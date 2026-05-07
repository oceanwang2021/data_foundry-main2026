"use client";

import { useMemo, useState } from "react";
import type { Requirement, WideTable, WideTableRecord, IndicatorGroup } from "@/lib/types";
import { cn } from "@/lib/utils";
import { persistWideTablePreview } from "@/lib/api-client";
import { buildIndicatorGroupPrompt } from "@/lib/indicator-group-prompt";

type Props = {
  requirement: Requirement;
  selectedWt?: WideTable;
  selectedWideTableRecords: WideTableRecord[];
  onUpdateWideTable: (wideTableId: string, updater: (wideTable: WideTable) => WideTable) => void;
  onRefreshData?: () => Promise<void>;
};

const DEFAULT_GROUP_PREFIX = "ig_default_";

function buildDefaultGroup(wideTable: WideTable): IndicatorGroup {
  return {
    id: `${DEFAULT_GROUP_PREFIX}${wideTable.id}`,
    wideTableId: wideTable.id,
    name: "统一提示词",
    indicatorColumns: wideTable.schema.columns
      .filter((column) => column.category === "indicator")
      .map((column) => column.name),
    priority: 1,
    description: "",
  };
}

function resolveGroups(wideTable: WideTable): IndicatorGroup[] {
  const userGroups = wideTable.indicatorGroups.filter(
    (group) => !group.id.startsWith(DEFAULT_GROUP_PREFIX),
  );
  if (userGroups.length > 0) {
    return userGroups;
  }

  const defaultGroup = wideTable.indicatorGroups.find((group) => group.id === `${DEFAULT_GROUP_PREFIX}${wideTable.id}`);
  const hasIndicators = wideTable.schema.columns.some((column) => column.category === "indicator");
  return defaultGroup ? [defaultGroup] : hasIndicators ? [buildDefaultGroup(wideTable)] : [];
}

function resolvePromptConfig(
  requirement: Requirement,
  wideTable: WideTable,
  group: IndicatorGroup,
): NonNullable<IndicatorGroup["promptConfig"]> {
  const generated = buildIndicatorGroupPrompt(requirement, wideTable, group);
  return {
    ...(group.promptConfig ?? {}),
    mode: "template",
    queryTemplate:
      group.promptConfig?.queryTemplate
      ?? group.promptConfig?.coreQueryRequirement
      ?? generated.sections.coreQueryRequirement,
    backgroundTemplate:
      group.promptConfig?.backgroundTemplate
      ?? group.promptConfig?.businessKnowledge
      ?? generated.sections.businessKnowledge,
    placeholderSchema: group.promptConfig?.placeholderSchema ?? buildPlaceholderSchema(wideTable),
    coreQueryRequirement: group.promptConfig?.coreQueryRequirement ?? generated.sections.coreQueryRequirement,
    businessKnowledge: group.promptConfig?.businessKnowledge ?? generated.sections.businessKnowledge,
    metricList: group.promptConfig?.metricList ?? generated.sections.metricList,
    dimensionColumns: group.promptConfig?.dimensionColumns ?? generated.sections.dimensionColumns,
    outputConstraints: group.promptConfig?.outputConstraints ?? generated.sections.outputConstraints,
    lastEditedAt: group.promptConfig?.lastEditedAt,
  };
}

function resolvePromptTemplate(
  requirement: Requirement,
  wideTable: WideTable,
  group: IndicatorGroup,
): string {
  if (group.promptTemplate?.trim()) {
    return group.promptTemplate;
  }
  return buildIndicatorGroupPrompt(requirement, wideTable, group).markdown;
}

function buildPlaceholderSchema(wideTable: WideTable): string[] {
  const placeholders = wideTable.schema.columns
    .filter((column) => column.category === "dimension" || column.isBusinessDate)
    .map((column) => column.name);
  const hasBusinessDate = wideTable.schema.columns.some(
    (column) => column.category === "dimension" && Boolean(column.isBusinessDate),
  );
  return Array.from(new Set([...(hasBusinessDate ? ["biz_date"] : []), ...placeholders]));
}

function updateGroupPrompt(
  requirement: Requirement,
  wideTable: WideTable,
  groupId: string,
  patch: {
    queryTemplate?: string;
    backgroundTemplate?: string;
    promptTemplate?: string;
  },
): WideTable {
  const now = new Date().toISOString();
  const groups = resolveGroups(wideTable);
  const nextGroups = groups.map((group) => {
    if (group.id !== groupId) {
      return group;
    }
    const config = resolvePromptConfig(requirement, wideTable, group);
    return {
      ...group,
      promptTemplate: patch.promptTemplate ?? group.promptTemplate,
      promptConfig: {
        ...config,
        ...("queryTemplate" in patch ? { queryTemplate: patch.queryTemplate } : {}),
        ...("backgroundTemplate" in patch ? { backgroundTemplate: patch.backgroundTemplate } : {}),
        mode: "template" as const,
        lastEditedAt: now,
      },
    };
  });

  return {
    ...wideTable,
    indicatorGroups: nextGroups,
    updatedAt: now,
  };
}

export default function RequirementPromptTemplateSection({
  requirement,
  selectedWt,
  selectedWideTableRecords,
  onUpdateWideTable,
  onRefreshData,
}: Props) {
  const [saving, setSaving] = useState(false);
  const [message, setMessage] = useState("");

  const groups = useMemo(
    () => (selectedWt ? resolveGroups(selectedWt) : []),
    [selectedWt],
  );
  const placeholders = useMemo(
    () => (selectedWt ? buildPlaceholderSchema(selectedWt) : []),
    [selectedWt],
  );

  const handleChange = (
    groupId: string,
    key: "queryTemplate" | "backgroundTemplate" | "promptTemplate",
    value: string,
  ) => {
    if (!selectedWt) return;
    onUpdateWideTable(selectedWt.id, (wideTable) => updateGroupPrompt(requirement, wideTable, groupId, { [key]: value }));
  };

  const handleSave = async () => {
    if (!selectedWt) return;
    setSaving(true);
    setMessage("");
    try {
      const normalized = {
        ...selectedWt,
        indicatorGroups: resolveGroups(selectedWt).map((group) => {
          const config = resolvePromptConfig(requirement, selectedWt, group);
          return {
            ...group,
            promptTemplate: resolvePromptTemplate(requirement, selectedWt, group),
            promptConfig: {
              ...config,
              mode: "template" as const,
              lastEditedAt: new Date().toISOString(),
            },
          };
        }),
      };
      await persistWideTablePreview(requirement.id, normalized, selectedWideTableRecords);
      onUpdateWideTable(selectedWt.id, () => normalized);
      setMessage("提示词模板已保存到当前需求的数据表配置中。");
      await onRefreshData?.();
    } catch (error) {
      setMessage(error instanceof Error ? error.message : "提示词模板保存失败。");
    } finally {
      setSaving(false);
    }
  };

  return (
    <section id="prompt-template" className="rounded-xl border bg-card p-6 space-y-5">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <h2 className="text-xl font-semibold">5. 提示词模板</h2>
          <p className="mt-1 text-sm text-muted-foreground">
            和维度范围、指标组一起维护。任务执行时会用维度列值替换模板占位符，再调用 AI 采集接口。
          </p>
        </div>
        <button
          type="button"
          onClick={() => void handleSave()}
          disabled={!selectedWt || saving}
          className={cn(
            "rounded-md px-3 py-2 text-xs font-medium",
            !selectedWt || saving
              ? "cursor-not-allowed bg-muted text-muted-foreground"
              : "bg-primary text-primary-foreground hover:opacity-90",
          )}
        >
          {saving ? "保存中..." : "保存提示词模板"}
        </button>
      </div>

      {!selectedWt ? (
        <div className="rounded-lg border border-dashed p-4 text-sm text-muted-foreground">
          请先完成表结构定义，再配置提示词模板。
        </div>
      ) : groups.length === 0 ? (
        <div className="rounded-lg border border-dashed p-4 text-sm text-muted-foreground">
          当前宽表没有指标列，暂不需要配置 AI 采集提示词。
        </div>
      ) : (
        <div className="space-y-4">
          <div className="rounded-lg bg-muted/40 p-3 text-xs text-muted-foreground">
            可用占位符：
            {placeholders.map((placeholder) => (
              <code key={placeholder} className="mx-1 rounded bg-background px-1.5 py-0.5 text-foreground">
                {`{{${placeholder}}}`}
              </code>
            ))}
          </div>

          {groups.map((group) => {
            const config = selectedWt ? resolvePromptConfig(requirement, selectedWt, group) : {};
            const promptTemplate = selectedWt ? resolvePromptTemplate(requirement, selectedWt, group) : "";
            return (
              <div key={group.id} className="rounded-xl border bg-background p-4 space-y-3">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <div>
                    <div className="font-medium">{group.name}</div>
                    <div className="text-xs text-muted-foreground">
                      指标：{group.indicatorColumns.length ? group.indicatorColumns.join("、") : "未分配指标"}
                    </div>
                  </div>
                  <div className="rounded-full bg-muted px-2 py-1 text-[11px] text-muted-foreground">
                    {group.indicatorColumns.length} 个指标
                  </div>
                </div>

                <label className="block space-y-1">
                  <span className="text-xs font-medium text-muted-foreground">Query 模板</span>
                  <textarea
                    value={config.queryTemplate ?? ""}
                    onChange={(event) => handleChange(group.id, "queryTemplate", event.target.value)}
                    rows={3}
                    className="w-full rounded-md border bg-card px-3 py-2 text-sm outline-none focus:border-primary"
                    placeholder="例如：采集 {{biz_date}} {{城市}} 的指标数据"
                  />
                </label>

                <label className="block space-y-1">
                  <span className="text-xs font-medium text-muted-foreground">Background 模板</span>
                  <textarea
                    value={config.backgroundTemplate ?? ""}
                    onChange={(event) => handleChange(group.id, "backgroundTemplate", event.target.value)}
                    rows={4}
                    className="w-full rounded-md border bg-card px-3 py-2 text-sm outline-none focus:border-primary"
                    placeholder="补充业务背景、来源偏好、口径说明"
                  />
                </label>

                <label className="block space-y-1">
                  <span className="text-xs font-medium text-muted-foreground">完整 Prompt 模板</span>
                  <textarea
                    value={promptTemplate}
                    onChange={(event) => handleChange(group.id, "promptTemplate", event.target.value)}
                    rows={8}
                    className="w-full rounded-md border bg-card px-3 py-2 font-mono text-xs outline-none focus:border-primary"
                    placeholder="完整 Markdown Prompt，可包含 {{维度列}} 占位符"
                  />
                </label>
              </div>
            );
          })}
        </div>
      )}

      {message ? (
        <div className="rounded-lg border bg-muted/30 px-3 py-2 text-xs text-muted-foreground">
          {message}
        </div>
      ) : null}
    </section>
  );
}
