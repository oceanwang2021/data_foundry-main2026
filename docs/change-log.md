# Data Foundry 改动日志

## 2026-05-06

### 真实 Agent API 接入
- Scheduler `AgentClient` 增加 `search-api` 协议，真实调用 `POST /api/search` 创建异步任务，并轮询 `GET /api/task/{task_id}/status`，完成后拉取 `GET /api/task/{task_id}/result`。
- `/api/search.query` 使用后端运行时生成的 `AgentExecutionRequest.renderedPrompt`，来源是 `AgentExecutionRequestAppService -> PromptRenderService.render(...)`，不是单独落库字段。
- `AgentExecutionResponse` 增加 `externalTaskId`、`traceId`、`finalReport`、`searchResults`、`rawResult`，用于承接当前 Agent 返回的未结构化报告。
- Backend 回调写入 `wide_table_rows.system_values_json`：`agent_external_task_id`、`agent_trace_id`、`agent_final_report`、`agent_search_results`、`agent_raw_result`；指标合成仍保留原逻辑，暂不从 `final_report` 里强行解析指标。
- 前端任务详情弹窗增加“Agent 原始返回”区域，可查看真实 API 返回的 `final_report`、外部 `task_id/trace_id` 和搜索结果。
- Scheduler 默认配置改为 `data-foundry.agent.base-url=http://118.196.116.160:3005`、`data-foundry.agent.protocol=search-api`，轮询间隔 5 秒，最长等待 10 分钟。
- 验证：`mvn -pl data-foundry-scheduler-service -am test -DskipTests`、`mvn -pl data-foundry-backend-service -am test -DskipTests`、`npm.cmd run build` 均通过。

### 调度可靠性改造
- 将 scheduler 从“创建即执行”的 Spring 事件触发模型，改造为 MySQL 持久化 `pending` 任务队列 + `@Scheduled` 定时扫描模型。
- 新增 `ScheduleDispatchService`，负责扫描可执行 `schedule_jobs`、抢占任务、提交线程池执行、调用 Agent、回调 backend。
- `schedule_jobs` 新建后默认进入 `pending`，真正被 dispatcher 抢占后再置为 `running`，避免服务重启或事件丢失导致任务不可恢复。
- 新增调度并发配置：`data-foundry.scheduler.dispatch.fixed-delay-ms`、`batch-size`、`max-concurrency`，默认 3 秒扫描、批量 20、并发 5。
- 增加失败退避重试：失败后按 1 分钟、5 分钟、15 分钟重试，超过 `max_retries` 后才最终置为 `failed`。
- 调整 scheduler DDL 脚本，新增 `planned_at`、`retry_count`、`max_retries`、`next_retry_at`、`idempotency_key`、`error_message`、`updated_at` 及调度扫描索引；脚本位于 `docs/sql/20260506_scheduler_reliable_dispatch.sql`，需手工执行。

### 后端执行链路优化
- backend 发起任务执行时不再依赖 scheduler 创建后立即执行，而是创建可恢复的 `pending` 调度任务。
- 默认关闭 `datafoundry.task.execution.placeholder-complete`，避免任务未真实执行就被标记为 completed。
- 修复前端传入的 `trigger_type`、`operator` 未透传问题，backend after-commit handler 创建 schedule job 时保留手动、试跑、重跑等触发语义。
- 保留既有 scheduler callback 入口，Agent 执行结果仍回写 fetch task 与 `wide_table_rows.indicator_values_json`，兼容当前执行结果合并逻辑。

### 前端调度与历史数据加载优化
- 前端调度创建与执行请求补充 `X-Idempotency-Key`，降低重复点击造成重复调度记录的风险。
- 前端将 scheduler 返回的 `pending` 映射为页面侧 `queued` 状态，便于区分“等待调度”和“执行中”。
- 修复宽表历史维度/参数行加载缺陷：原逻辑按宽表读取失败时静默吞错为空，导致用户看不到之前录入的数据；现改为按宽表读取失败或为空时，兜底按 requirement 读取历史行并合并去重。

### 验证
- `mvn -pl data-foundry-scheduler-service -am clean test -DskipTests` 通过。
- `mvn -pl data-foundry-backend-service -am clean test -DskipTests` 通过。
- `npm.cmd run build` 通过。

## 2026-04-29

### AI采集数据链路
- 补齐 `wide_table_rows` 后端落表链路：需求侧保存参数表时同步写入参数行，`indicator_values_json` 初始为空，用于承接 Agent JSON 结果。
- 新增宽表行查询与编辑接口：`GET /api/wide-tables/{wideTableId}/rows`、`GET /api/projects/{projectId}/requirements/{requirementId}/rows`、`PUT /api/wide-tables/{wideTableId}/rows/{rowId}`。
- 任务生成优先基于 `wide_table_rows` 的真实参数行，不再依赖维度笛卡尔积；无参数行时保留旧逻辑兜底。
- 试运行改为优先抽取已保存参数行生成任务，并复用真实 `row_id`、`business_date` 与维度 JSON。
- Scheduler 回调增加 Agent 指标结果透传，Backend 将指标 JSON 合并回对应 `wide_table_rows.indicator_values_json`；目标表同步暂缓。
- 手动数据库脚本已补充到 `docs/sql/2026-04-29-add-wide-table-rows.sql`，Flyway 增量脚本同步补齐为 `V004__add_wide_table_rows.sql`。

### 测试数据
- 重写 `db/mysql/backend/003_seed_sample_data.sql`：删除旧迁移样例，改成小规模、可读、贴合当前 AI 采集流程的种子数据。
- 新样例覆盖自动驾驶运行中需求、自动驾驶草稿需求、创新药 ready 需求，并包含提示词模板、参数行、任务组、采集任务和部分 Agent 回写结果。
- `004_rebuild_and_seed.sql` 描述同步改为加载当前样例数据。

用于持续记录本项目的平台化改造进展。后续每次改动追加到最新日期下，保持简洁、可追溯。

## 2026-04-28

### Schema 锁定整改
- 需求提交后不再锁定 Schema；字段元数据、时间字段角色、维度范围仍可在需求编辑页持续调整。
- 后端取消 `schema_locked` 对需求定义和宽表更新的拦截；提交到 ready 仅表示可执行，不代表冻结。
- 调整字段或维度后继续沿用现有计划版本/失效机制，由后续任务计划重建承接影响。

### 采集参数表
- 将“数据范围”的主输入从维度枚举调整为“采集参数表”：每行是一组提示词变量，按行替换占位符，不再默认做维度笛卡尔积。
- 页面支持手动新增/编辑参数行、从 Excel 复制粘贴表格、CSV/TSV 导入，并可保存参数行作为后续任务生成依据。
- 新增 `target_tables` SQL 预览来源：选择目标表后执行受控 `SELECT` 查询，将查询结果载入参数表。

### Agent 采集链路
- 根据 `API_REFERENCE.md` 补齐 AI 采集搜索任务创建链路，Agent 接收 `query`、`background`、渲染后提示词与占位符变量。
- Scheduler 执行任务时改为从 Backend 获取完整 Agent 请求体，再调用 Agent 服务，并按任务回写执行结果。
- 保持 Spring Boot `2.7.18`、Java 8 兼容，避免引入 Boot 3 / Spring 6 API。

### 提示词模板
- 提示词配置存储继续沿用 `wide_tables.indicator_groups_json`，不新增表结构。
- 指标组支持 `queryTemplate`、`backgroundTemplate`、`promptTemplate`、`placeholderSchema`。
- 后端新增提示词渲染/预览能力，按维度值替换模板占位符。
- 前端支持手动编辑提示词模板，并保存到宽表指标组配置中。

### 试运行
- 新增需求级试运行接口，基于少量业务日期和维度值生成试运行任务。
- 试运行逻辑复用已保存提示词模板，生成任务后调用现有采集执行链路。

### 需求详情加载优化
- 进入具体需求时改为先加载项目、当前需求和主宽表，页面先渲染。
- 宽表行、任务组、采集任务、验收单、调度记录改为后台补齐，避免“正在加载需求数据...”长时间阻塞。
- 后端单需求接口补齐主宽表返回，支持前端轻量加载路径。

### 页面结构重构
- 取消需求详情页内部重复的“需求 / 任务 / 验收”顶部 Tab。
- 左侧“需求管理 / 采集任务管理 / 数据验收”分别进入对应视图。
- 提示词模板从任务管理迁移到需求定义流程，放在数据范围/指标组之后，作为第 5 步维护。
- 任务管理只保留采集任务与数据产出相关能力，不再承担提示词编辑。

### 时间字段与更新策略
- 需求管理界面新增“时间字段角色”，区分业务时间维度、采集运行时间、无业务时间。
- 业务时间维度参与 AI 搜索、任务拆分、宽表维度和提示词占位符，例如 `{{biz_date}}`。
- 采集运行时间仅作为系统审计字段记录任务运行时间，不参与 Query/Background。
- 数据范围不再强制用 `never` 表示持续更新，历史覆盖范围与未来更新策略解耦。
- 更新策略新增“执行时间到业务期映射”说明，明确调度日期需要先映射为业务期后再填充占位符。

### 启动与验证
- 修正本地启动脚本中的 Java/Maven 路径，统一使用当前环境可用的 Java 8 和 Maven。
- 后端相关模块通过 `mvn -pl data-foundry-backend-service -am test -DskipTests` 验证。
- 前端 `tsc --noEmit` 仍存在历史遗留类型问题，集中在 `collection-tasks` 与 `app/api/[...path]/route.ts`，当前改造未新增这些错误。
