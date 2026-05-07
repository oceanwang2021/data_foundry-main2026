# Agent Prompt Template Optimization

Date: 2026-04-28

## Scope

This optimization keeps the current project framework unchanged:

- Spring Boot remains 2.7.18.
- Java target remains 1.8.
- Frontend remains Next.js 13 / React 18.
- Service boundaries remain backend-service / scheduler-service / agent-service.
- Prompt templates remain stored in `wide_tables.indicator_groups_json`.

## What Changed

### 0. Startup script cleanup

The existing Windows startup scripts were kept, but their local Java/Maven paths were made consistent:

- `start-backend.cmd`
- `start-scheduler.cmd`
- `start-agent.cmd`

This fixes a leading space in backend `JAVA_HOME` and removes stale `G:\apache-maven...` references from scheduler/agent scripts.

### 1. Prompt data model

`indicator_groups_json` now supports template-oriented prompt fields while keeping legacy section fields compatible.

Recommended structure:

```json
{
  "id": "ig_xxx",
  "name": "indicator group",
  "indicator_keys": ["metric_a"],
  "prompt_template": "查询主题：{{query}}\n背景信息：{{background}}\n当前维度：{{dimension_lines}}",
  "prompt_config": {
    "mode": "template",
    "query_template": "{{dimension.company}} {{indicator_group.name}} {{indicator_list}}",
    "background_template": "{{requirement.background_knowledge}}\n{{collection.preferred_sites}}",
    "placeholder_schema": [
      "query",
      "background",
      "requirement.title",
      "requirement.background_knowledge",
      "wide_table.name",
      "indicator_group.name",
      "indicator_list",
      "dimension_lines",
      "dimension.company",
      "collection.preferred_sites"
    ],
    "last_edited_at": "2026-04-28T00:00:00Z"
  }
}
```

Legacy fields such as `core_query_requirement`, `business_knowledge`, `metric_list`, `dimension_columns`, and `output_constraints` are still readable and can act as fallback content.

### 2. Backend rendering

Added backend-side prompt rendering so Agent does not need to understand requirement, wide table, or dimension semantics.

Key files:

- `data-foundry-backend-service/src/main/java/com/huatai/datafoundry/backend/task/application/service/PromptRenderService.java`
- `data-foundry-backend-service/src/main/java/com/huatai/datafoundry/backend/task/application/service/AgentExecutionRequestAppService.java`
- `data-foundry-backend-service/src/main/java/com/huatai/datafoundry/backend/requirement/interfaces/web/legacy/IndicatorGroupPromptPreviewLegacyController.java`
- `data-foundry-backend-service/src/main/java/com/huatai/datafoundry/backend/task/interfaces/web/internal/SchedulerAgentRequestController.java`

Rendered output includes:

- `query`
- `background`
- `renderedPrompt`
- `promptTemplate`
- `promptVariables`

### 3. Scheduler integration

Scheduler no longer sends an empty minimal Agent request. It now asks backend for the full task-level Agent request before calling agent-service.

Key files:

- `data-foundry-scheduler-service/src/main/java/com/huatai/datafoundry/scheduler/schedule/domain/gateway/BackendGateway.java`
- `data-foundry-scheduler-service/src/main/java/com/huatai/datafoundry/scheduler/schedule/infrastructure/client/BackendClient.java`
- `data-foundry-scheduler-service/src/main/java/com/huatai/datafoundry/scheduler/schedule/application/handler/ScheduleJobCreatedHandler.java`

### 4. Agent compatibility

Agent request contract now includes the rendered prompt fields.

Key files:

- `data-foundry-common-contract/src/main/java/com/huatai/datafoundry/contract/agent/AgentExecutionRequest.java`
- `data-foundry-agent-service/src/main/java/com/huatai/datafoundry/agent/agent/application/service/MockAgentService.java`

`MockAgentService` now prefers `request.query` when building retrieval task queries, while remaining compatible with old dimension-based fallback behavior.

### 5. Frontend compatibility

Frontend types and API serialization now preserve the new prompt template fields under `prompt_config`.

Key files:

- `data-foundry-frontend/lib/types.ts`
- `data-foundry-frontend/lib/api-client.ts`
- `data-foundry-frontend/components/RequirementTasksPanel.tsx`

The existing prompt management UI is kept compatible. It still supports the current section/markdown workflow, while saved data is normalized with template fields for backend rendering.

## New APIs

### Prompt preview

```http
POST /api/requirements/{requirementId}/wide-tables/{wideTableId}/indicator-groups/{groupId}/prompt-preview
```

Request:

```json
{
  "dimension_values": {
    "company": "Example Corp"
  },
  "business_date": "2026-04"
}
```

Response:

```json
{
  "query": "...",
  "background": "...",
  "rendered_prompt": "...",
  "prompt_template": "...",
  "variables": {
    "dimension.company": "Example Corp"
  },
  "placeholder_schema": ["dimension.company"]
}
```

### Scheduler internal request lookup

```http
GET /internal/scheduler/tasks/{taskId}/agent-request
GET /internal/scheduler/task-groups/{taskGroupId}/agent-requests
```

These endpoints reuse the existing optional `X-Internal-Token` callback protection.

## Verification

The following Java modules compile successfully with Java 8 and the existing Spring Boot 2.7.18 setup:

```powershell
mvn -pl data-foundry-backend-service -am clean test -DskipTests
mvn -pl data-foundry-scheduler-service -am test -DskipTests
mvn -pl data-foundry-agent-service -am test -DskipTests
```

Frontend type checking was run with:

```powershell
npx.cmd tsc --noEmit
```

The prompt-related changes no longer produce TypeScript errors. Remaining TypeScript errors are pre-existing project configuration/page issues around ES target iteration and `collection-tasks`.
