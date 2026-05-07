# Data Foundry 功能概览

## 1. 需求管理

### Schema 锁定整改
- 需求提交后不再锁定 Schema；字段元数据、时间字段角色、维度范围仍可在需求编辑页持续调整
- 后端取消 `schema_locked` 对需求定义和宽表更新的拦截
- 提交到 ready 仅表示可执行，不代表冻结
- 调整字段或维度后继续沿用现有计划版本/失效机制

### 需求详情加载优化
- 进入具体需求时改为先加载项目、当前需求和主宽表，页面先渲染
- 宽表行、任务组、采集任务、验收单、调度记录改为后台补齐
- 后端单需求接口补齐主宽表返回，支持前端轻量加载路径

## 2. 数据采集

### 采集参数表
- 将"数据范围"的主输入从维度枚举调整为"采集参数表"
- 每行是一组提示词变量，按行替换占位符，不再默认做维度笛卡尔积
- 页面支持手动新增/编辑参数行、从 Excel 复制粘贴表格、CSV/TSV 导入
- 支持从目标表 SQL 查询结果载入参数表
- 可保存参数行作为后续任务生成依据

### Agent 采集链路
- 根据 API 文档补齐 AI 采集搜索任务创建链路
- Agent 接收 `query`、`background`、渲染后提示词与占位符变量
- Scheduler 执行任务时改为从 Backend 获取完整 Agent 请求体
- Scheduler 调用 Agent 服务后按任务回写执行结果
- 保持 Spring Boot 2.7.18、Java 8 兼容

### 提示词模板
- 提示词配置存储沿用 `wide_tables.indicator_groups_json`
- 指标组支持 `queryTemplate`、`backgroundTemplate`、`promptTemplate`、`placeholderSchema`
- 后端支持提示词渲染/预览，按维度值替换模板占位符
- 前端支持手动编辑提示词模板，并保存到宽表指标组配置中

### 试运行
- 新增需求级试运行接口，基于少量业务日期和维度值生成试运行任务
- 试运行逻辑复用已保存提示词模板
- 优先抽取已保存参数行生成任务，复用真实 row_id、business_date 与维度 JSON

### 时间字段与更新策略
- 新增"时间字段角色"：业务时间维度、采集运行时间、无业务时间
- 业务时间维度参与 AI 搜索、任务拆分、宽表维度和提示词占位符
- 采集运行时间仅作为系统审计字段，不参与 Query/Background
- 数据范围与更新策略解耦
- 新增"执行时间到业务期映射"说明

## 3. 调度系统

### 调度可靠性改造
- 从"创建即执行"的 Spring 事件触发模型，改造为 MySQL 持久化 `pending` 任务队列 + 定时扫描模型
- 新增 `ScheduleDispatchService`，负责扫描可执行任务、抢占任务、提交线程池执行
- `schedule_jobs` 新建后默认进入 `pending`，真正被 dispatcher 抢占后再置为 `running`
- 配置项：`data-foundry.scheduler.dispatch.fixed-delay-ms`、`batch-size`、`max-concurrency`
- 默认：3 秒扫描、批量 20、并发 5
- 增加失败退避重试：1 分钟 → 5 分钟 → 15 分钟，超过 max_retries 后置为 failed

### 后端执行链路优化
- Backend 发起任务执行时不再依赖 scheduler 创建后立即执行
- 默认关闭 `datafoundry.task.execution.placeholder-complete`
- Backend after-commit handler 创建 schedule job 时保留手动、试跑、重跑等触发语义

## 4. 数据存储与回写

### AI采集数据链路
- 补齐 `wide_table_rows` 后端落表链路
- 需求侧保存参数表时同步写入参数行
- `indicator_values_json` 初始为空，用于承接 Agent JSON 结果
- 新增接口：`GET /api/wide-tables/{wideTableId}/rows`、`GET /api/projects/{projectId}/requirements/{requirementId}/rows`、`PUT /api/wide-tables/{wideTableId}/rows/{rowId}`
- 任务生成优先基于 `wide_table_rows` 的真实参数行，不再依赖维度笛卡尔积

### 真实 Agent API 接入
- Scheduler 增加 `search-api` 协议，调用 `POST /api/search` 创建异步任务
- 轮询 `GET /api/task/{task_id}/status`，完成后拉取 `GET /api/task/{task_id}/result`
- 使用后端运行时生成的 `AgentExecutionRequest.renderedPrompt`
- `AgentExecutionResponse` 增加 `externalTaskId`、`traceId`、`finalReport`、`searchResults`、`rawResult`
- Backend 回调写入 `wide_table_rows.system_values_json`：
  - `agent_external_task_id`
  - `agent_trace_id`
  - `agent_final_report`
  - `agent_search_results`
  - `agent_raw_result`
- 指标合成保留原逻辑，暂不从 `final_report` 里强行解析指标

## 5. 前端优化

### 调度与历史数据加载
- 前端调度创建与执行请求补充 `X-Idempotency-Key`，降低重复点击风险
- 将 scheduler 返回的 `pending` 映射为页面侧 `queued` 状态
- 修复宽表历史维度/参数行加载缺陷：按宽表读取失败时兜底按 requirement 读取历史行并合并去重

### 页面结构重构
- 取消需求详情页内部重复的"需求 / 任务 / 验收"顶部 Tab
- 左侧"需求管理 / 采集任务管理 / 数据验收"分别进入对应视图
- 提示词模板从任务管理迁移到需求定义流程，放在数据范围/指标组之后
- 任务管理只保留采集任务与数据产出相关能力

### 任务详情弹窗
- 新增"Agent 原始返回"区域，可查看 `final_report`、外部 `task_id/trace_id` 和搜索结果

## 6. 数据库

### 表结构
- `schedule_jobs`：新增 `planned_at`、`retry_count`、`max_retries`、`next_retry_at`、`idempotency_key`、`error_message`、`updated_at` 及调度扫描索引
- `wide_table_rows`：新增行记录表，用于存储采集参数和 Agent 执行结果

## 7. 配置

### 默认配置
- Scheduler：`data-foundry.agent.base-url=http://118.196.116.160:3005`
- 协议：`data-foundry.agent.protocol=search-api`
- 轮询间隔：5 秒，最长等待 10 分钟
- 调度：`data-foundry.scheduler.dispatch.fixed-delay-ms=3000`、`batch-size=20`、`max-concurrency=5`