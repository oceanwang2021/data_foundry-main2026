-- Seed sample data for Data Foundry (MySQL)
--
-- Goal:
-- 1) Keep the sample small and readable.
-- 2) Match the current AI collection flow:
--    target table schema -> requirement -> wide_tables prompt templates -> wide_table_rows parameter rows
--    -> task_groups/fetch_tasks -> Agent JSON result back to wide_table_rows.indicator_values_json.
-- 3) Do not seed target table sync result; target table synchronization is intentionally deferred.

SET NAMES utf8mb4;
SET sql_safe_updates = 0;

START TRANSACTION;

INSERT INTO projects (
  id, sort_order, name, created_by, owner_team, description, status, business_background, data_source, created_at, updated_at
) VALUES
(
  'PROJ-AUTODRIVE',
  1,
  '自动驾驶',
  'system',
  'AI数据采集团队',
  '围绕自动驾驶运营、安全和监管披露构建 AI 采集样例。',
  'active',
  '面向月度经营跟踪，优先采集公司、城市、业务月份对应的公开披露信息。',
  JSON_OBJECT(
    'search', JSON_OBJECT(
      'engines', JSON_ARRAY('bing', 'volcano'),
      'sites', JSON_ARRAY('site:baidu.com', 'site:pony.ai', 'site:waymo.com', 'site:dmv.ca.gov'),
      'sitePolicy', 'preferred'
    ),
    'knowledgeBases', JSON_ARRAY('kb_autodrive_industry'),
    'fixedUrls', JSON_ARRAY('https://apollo.auto/', 'https://pony.ai/', 'https://waymo.com/safety/')
  ),
  NOW(),
  NOW()
),
(
  'PROJ-PHARMA',
  2,
  '创新药',
  'system',
  'AI数据采集团队',
  '围绕临床试验疗效、安全性和监管披露构建 AI 采集样例。',
  'active',
  '面向医药投研场景，按药物、适应症和披露年份组织结构化采集。',
  JSON_OBJECT(
    'search', JSON_OBJECT(
      'engines', JSON_ARRAY('volcano'),
      'sites', JSON_ARRAY('site:clinicaltrials.gov', 'site:fda.gov', 'site:asco.org'),
      'sitePolicy', 'whitelist'
    ),
    'knowledgeBases', JSON_ARRAY('kb_pharma_reports'),
    'fixedUrls', JSON_ARRAY('https://clinicaltrials.gov/', 'https://www.fda.gov/')
  ),
  NOW(),
  NOW()
);

INSERT INTO requirements (
  id, sort_order, project_id, title, phase, parent_requirement_id, schema_locked, status,
  owner, assignee, business_goal, background_knowledge, business_boundary, delivery_scope,
  data_update_enabled, data_update_mode, processing_rule_drafts, collection_policy, created_at, updated_at
) VALUES
(
  'REQ-AD-L4-OPS',
  1,
  'PROJ-AUTODRIVE',
  '智驾-L4运营安全情况-AI',
  'production',
  NULL,
  0,
  'running',
  'wang',
  'zhao',
  '按公司、城市、业务月份采集 L4 自动驾驶运营与安全指标，用于月度跟踪。',
  '业务日期 biz_date 是提示词占位符，表示数据归属月份；采集执行时间只记录在系统字段中，不替代 biz_date。',
  '仅采集公开资料可验证的数据；缺失值保留 NULL 并记录原因。',
  '输出到宽表行后先在平台验收，目标表同步链路暂不启用。',
  1,
  'incremental',
  JSON_ARRAY(),
  JSON_OBJECT(
    'search_engines', JSON_ARRAY('bing', 'volcano'),
    'preferred_sites', JSON_ARRAY('site:baidu.com', 'site:pony.ai', 'site:waymo.com', 'site:dmv.ca.gov'),
    'site_policy', 'preferred',
    'knowledge_bases', JSON_ARRAY('kb_autodrive_industry'),
    'fixed_urls', JSON_ARRAY('https://apollo.auto/', 'https://pony.ai/', 'https://waymo.com/safety/'),
    'null_policy', '未披露或无法交叉验证时填写 NULL，不能用 0 代替缺失。',
    'source_priority', '监管披露 > 公司官网/安全报告 > 行业报告 > 媒体报道。',
    'value_format', 'biz_date 使用 YYYY-MM；数值列保留原始单位说明。'
  ),
  NOW(),
  NOW()
),
(
  'REQ-AD-L4-DRAFT',
  2,
  'PROJ-AUTODRIVE',
  'Robotaxi城市覆盖试采集',
  'production',
  NULL,
  0,
  'draft',
  'li',
  'chen',
  '验证新需求从 Schema、参数表、提示词到试运行的编辑体验。',
  '该需求保留为草稿，便于在页面上修改字段、参数行和提示词模板。',
  '暂不生成正式任务。',
  '保存参数表后可手动发起试运行。',
  0,
  NULL,
  JSON_ARRAY(),
  JSON_OBJECT(
    'search_engines', JSON_ARRAY('bing'),
    'preferred_sites', JSON_ARRAY('site:baidu.com', 'site:pony.ai', 'site:waymo.com'),
    'site_policy', 'preferred',
    'knowledge_bases', JSON_ARRAY('kb_autodrive_industry'),
    'fixed_urls', JSON_ARRAY(),
    'null_policy', '缺失值保留 NULL。',
    'source_priority', '公司官网优先。',
    'value_format', '城市名称使用中文。'
  ),
  NOW(),
  NOW()
),
(
  'REQ-PHARMA-ADC',
  1,
  'PROJ-PHARMA',
  'ADC三期疗效披露-AI',
  'production',
  NULL,
  0,
  'ready',
  'sun',
  'xu',
  '按药物、适应症和披露年份采集三期临床疗效与安全性指标。',
  'biz_date 在该需求中表示披露年份，不是采集任务执行日期。',
  '仅采集可追溯到注册库、监管文件或会议摘要的数据。',
  '用于演示多行业需求、不同业务时间粒度和提示词占位符。',
  0,
  NULL,
  JSON_ARRAY(),
  JSON_OBJECT(
    'search_engines', JSON_ARRAY('volcano'),
    'preferred_sites', JSON_ARRAY('site:clinicaltrials.gov', 'site:fda.gov', 'site:asco.org'),
    'site_policy', 'whitelist',
    'knowledge_bases', JSON_ARRAY('kb_pharma_reports'),
    'fixed_urls', JSON_ARRAY('https://clinicaltrials.gov/', 'https://www.fda.gov/'),
    'null_policy', '无法验证时填写 NULL，并保留来源说明。',
    'source_priority', 'ClinicalTrials / FDA > 学术会议摘要 > 公司公告。',
    'value_format', 'ORR/TEAE 使用百分比数值，PFS 使用月。'
  ),
  NOW(),
  NOW()
);

INSERT INTO wide_tables (
  id, sort_order, requirement_id, title, description, table_name, schema_version,
  schema_json, scope_json, indicator_groups_json, schedule_rules_json,
  semantic_time_axis, collection_coverage_mode, status, record_count, created_at, updated_at
) VALUES
(
  'WT-AD-L4',
  1,
  'REQ-AD-L4-OPS',
  'L4运营安全月度宽表',
  '参数表一行代表一个公司、城市、业务月份的采集单元。',
  'ads_autodrive_safety',
  1,
  JSON_OBJECT(
    'table_name', 'ads_autodrive_safety',
    'version', 1,
    'id_column', JSON_OBJECT('key', 'id', 'name', '行ID', 'role', 'id', 'data_type', 'integer', 'description', '宽表行主键。', 'required', true, 'unit', NULL, 'is_business_date', false),
    'dimension_columns', JSON_ARRAY(
      JSON_OBJECT('key', 'company', 'name', '公司', 'role', 'dimension', 'data_type', 'string', 'description', '采集对象公司。', 'required', true, 'unit', NULL, 'is_business_date', false),
      JSON_OBJECT('key', 'city', 'name', '城市', 'role', 'dimension', 'data_type', 'string', 'description', '业务发生城市。', 'required', true, 'unit', NULL, 'is_business_date', false),
      JSON_OBJECT('key', 'biz_date', 'name', '业务日期', 'role', 'dimension', 'data_type', 'date', 'description', '业务归属月份，参与提示词替换。', 'required', true, 'unit', NULL, 'is_business_date', true)
    ),
    'indicator_columns', JSON_ARRAY(
      JSON_OBJECT('key', 'autonomous_mileage_km', 'name', '自动驾驶里程', 'role', 'indicator', 'data_type', 'number', 'description', '业务月份内或截至业务月份的自动驾驶里程。', 'required', false, 'unit', '公里', 'is_business_date', false),
      JSON_OBJECT('key', 'fleet_size', 'name', '运营车辆数', 'role', 'indicator', 'data_type', 'number', 'description', '业务月份对应城市的运营车辆数。', 'required', false, 'unit', '辆', 'is_business_date', false),
      JSON_OBJECT('key', 'incident_rate', 'name', '事故率', 'role', 'indicator', 'data_type', 'number', 'description', '按百万公里归一化的事故率。', 'required', false, 'unit', '次/百万公里', 'is_business_date', false)
    ),
    'system_columns', JSON_ARRAY(
      JSON_OBJECT('key', 'row_status', 'name', '行状态', 'role', 'system', 'data_type', 'string', 'description', '平台维护的采集状态。', 'required', false, 'unit', NULL, 'is_business_date', false),
      JSON_OBJECT('key', 'last_task_id', 'name', '最近任务ID', 'role', 'system', 'data_type', 'string', 'description', '最近一次采集任务。', 'required', false, 'unit', NULL, 'is_business_date', false),
      JSON_OBJECT('key', 'updated_at', 'name', '更新时间', 'role', 'system', 'data_type', 'datetime', 'description', '最近一次回写时间。', 'required', false, 'unit', NULL, 'is_business_date', false)
    )
  ),
  JSON_OBJECT(
    'business_date', JSON_OBJECT('column_key', 'biz_date', 'start', '2024-12', 'end', '2025-01', 'frequency', 'monthly', 'latest_year_quarterly', false),
    'dimensions', JSON_ARRAY(
      JSON_OBJECT('column_key', 'company', 'values', JSON_ARRAY()),
      JSON_OBJECT('column_key', 'city', 'values', JSON_ARRAY())
    )
  ),
  JSON_ARRAY(
    JSON_OBJECT(
      'id', 'IG-AD-L4-OPS',
      'name', '运营指标',
      'indicator_keys', JSON_ARRAY('autonomous_mileage_km', 'fleet_size'),
      'execution_mode', 'agent',
      'default_agent', 'ai-collection-search',
      'prompt_template', '采集 {{biz_date}} {{city}} {{company}} 的 L4 自动驾驶运营指标。',
      'prompt_config', JSON_OBJECT(
        'mode', 'template',
        'query_template', '采集{{biz_date}} {{city}} {{company}} L4自动驾驶运营数据，包括自动驾驶里程和运营车辆数。',
        'background_template', '你是 Data Foundry AI采集Agent。请优先使用监管披露、公司官网和安全报告，输出可追溯来源。当前公司={{company}}，城市={{city}}，业务日期={{biz_date}}。',
        'placeholder_schema', JSON_ARRAY('company', 'city', 'biz_date'),
        'core_query_requirement', '只返回公开资料可验证的数据。',
        'business_knowledge', 'biz_date 表示业务归属月份，不是采集执行时间。',
        'output_constraints', '无法确认时返回 null，并给出原因。',
        'last_edited_at', '2026-04-29T10:00:00+08:00'
      ),
      'description', '采集运营里程和车辆规模。',
      'priority', 10,
      'timeout_seconds', 600,
      'source_preference', JSON_ARRAY('监管披露', '公司官网', '安全报告')
    ),
    JSON_OBJECT(
      'id', 'IG-AD-L4-SAFETY',
      'name', '安全指标',
      'indicator_keys', JSON_ARRAY('incident_rate'),
      'execution_mode', 'agent',
      'default_agent', 'ai-collection-search',
      'prompt_template', '采集 {{biz_date}} {{city}} {{company}} 的 L4 自动驾驶安全指标。',
      'prompt_config', JSON_OBJECT(
        'mode', 'template',
        'query_template', '采集{{biz_date}} {{city}} {{company}} 自动驾驶事故率或安全事件披露，按百万公里口径归一化。',
        'background_template', '你是 Data Foundry AI采集Agent。请区分测试里程、商业运营里程和安全事件口径。当前公司={{company}}，城市={{city}}，业务日期={{biz_date}}。',
        'placeholder_schema', JSON_ARRAY('company', 'city', 'biz_date'),
        'core_query_requirement', '优先采集监管披露和安全报告。',
        'business_knowledge', '事故率缺少分母时不得自行估算。',
        'output_constraints', '返回 value、value_description、data_source、source_link、quote_text、confidence。',
        'last_edited_at', '2026-04-29T10:05:00+08:00'
      ),
      'description', '采集事故率或安全事件归一化指标。',
      'priority', 20,
      'timeout_seconds', 600,
      'source_preference', JSON_ARRAY('监管披露', '安全报告')
    )
  ),
  JSON_ARRAY(JSON_OBJECT('id', 'SR-AD-L4-MONTHLY', 'frequency', 'monthly', 'trigger_time', '09:30', 'auto_retry_limit', 2, 'enabled', true)),
  'business_date',
  'incremental_by_business_date',
  'active',
  4,
  NOW(),
  NOW()
),
(
  'WT-AD-CITY-DRAFT',
  1,
  'REQ-AD-L4-DRAFT',
  'Robotaxi城市覆盖宽表',
  '草稿示例：可在页面上直接修改 Schema、参数表和提示词。',
  'ads_robotaxi_city_coverage',
  1,
  JSON_OBJECT(
    'table_name', 'ads_robotaxi_city_coverage',
    'version', 1,
    'id_column', JSON_OBJECT('key', 'id', 'name', '行ID', 'role', 'id', 'data_type', 'integer', 'description', '宽表行主键。', 'required', true, 'unit', NULL, 'is_business_date', false),
    'dimension_columns', JSON_ARRAY(
      JSON_OBJECT('key', 'company', 'name', '公司', 'role', 'dimension', 'data_type', 'string', 'description', '采集对象公司。', 'required', true, 'unit', NULL, 'is_business_date', false),
      JSON_OBJECT('key', 'city', 'name', '城市', 'role', 'dimension', 'data_type', 'string', 'description', '城市。', 'required', true, 'unit', NULL, 'is_business_date', false),
      JSON_OBJECT('key', 'biz_date', 'name', '业务日期', 'role', 'dimension', 'data_type', 'date', 'description', '业务归属月份。', 'required', true, 'unit', NULL, 'is_business_date', true)
    ),
    'indicator_columns', JSON_ARRAY(
      JSON_OBJECT('key', 'service_status', 'name', '服务状态', 'role', 'indicator', 'data_type', 'string', 'description', '是否开放商业化或示范运营。', 'required', false, 'unit', NULL, 'is_business_date', false),
      JSON_OBJECT('key', 'coverage_area', 'name', '覆盖区域', 'role', 'indicator', 'data_type', 'string', 'description', '公开披露的服务覆盖区域。', 'required', false, 'unit', NULL, 'is_business_date', false)
    ),
    'system_columns', JSON_ARRAY(
      JSON_OBJECT('key', 'row_status', 'name', '行状态', 'role', 'system', 'data_type', 'string', 'description', '平台维护的采集状态。', 'required', false, 'unit', NULL, 'is_business_date', false),
      JSON_OBJECT('key', 'updated_at', 'name', '更新时间', 'role', 'system', 'data_type', 'datetime', 'description', '最近一次回写时间。', 'required', false, 'unit', NULL, 'is_business_date', false)
    )
  ),
  JSON_OBJECT(
    'business_date', JSON_OBJECT('column_key', 'biz_date', 'start', '2025-01', 'end', '2025-01', 'frequency', 'monthly', 'latest_year_quarterly', false),
    'dimensions', JSON_ARRAY()
  ),
  JSON_ARRAY(
    JSON_OBJECT(
      'id', 'IG-AD-CITY-COVERAGE',
      'name', '城市覆盖',
      'indicator_keys', JSON_ARRAY('service_status', 'coverage_area'),
      'execution_mode', 'agent',
      'default_agent', 'ai-collection-search',
      'prompt_template', '采集 {{biz_date}} {{city}} {{company}} Robotaxi 城市覆盖情况。',
      'prompt_config', JSON_OBJECT(
        'mode', 'template',
        'query_template', '采集{{biz_date}} {{city}} {{company}} Robotaxi服务状态和覆盖区域。',
        'background_template', '这是草稿需求，可用于测试提示词模板和参数表编辑。公司={{company}}，城市={{city}}，业务日期={{biz_date}}。',
        'placeholder_schema', JSON_ARRAY('company', 'city', 'biz_date'),
        'output_constraints', '输出可追溯来源。',
        'last_edited_at', '2026-04-29T10:10:00+08:00'
      ),
      'description', '草稿试运行指标组。',
      'priority', 10,
      'timeout_seconds', 600,
      'source_preference', JSON_ARRAY('公司官网')
    )
  ),
  JSON_ARRAY(),
  'business_date',
  'incremental_by_business_date',
  'draft',
  2,
  NOW(),
  NOW()
),
(
  'WT-PHARMA-ADC',
  1,
  'REQ-PHARMA-ADC',
  'ADC三期临床披露宽表',
  '参数表一行代表一个药物、适应症、披露年份的采集单元。',
  'ads_adc_phase3_clinical',
  1,
  JSON_OBJECT(
    'table_name', 'ads_adc_phase3_clinical',
    'version', 1,
    'id_column', JSON_OBJECT('key', 'id', 'name', '行ID', 'role', 'id', 'data_type', 'integer', 'description', '宽表行主键。', 'required', true, 'unit', NULL, 'is_business_date', false),
    'dimension_columns', JSON_ARRAY(
      JSON_OBJECT('key', 'drug_name', 'name', '药物', 'role', 'dimension', 'data_type', 'string', 'description', '药物名称。', 'required', true, 'unit', NULL, 'is_business_date', false),
      JSON_OBJECT('key', 'indication', 'name', '适应症', 'role', 'dimension', 'data_type', 'string', 'description', '临床适应症。', 'required', true, 'unit', NULL, 'is_business_date', false),
      JSON_OBJECT('key', 'biz_date', 'name', '业务日期', 'role', 'dimension', 'data_type', 'date', 'description', '披露年份。', 'required', true, 'unit', NULL, 'is_business_date', true)
    ),
    'indicator_columns', JSON_ARRAY(
      JSON_OBJECT('key', 'orr', 'name', 'ORR', 'role', 'indicator', 'data_type', 'number', 'description', '客观缓解率。', 'required', false, 'unit', '%', 'is_business_date', false),
      JSON_OBJECT('key', 'pfs_month', 'name', 'PFS', 'role', 'indicator', 'data_type', 'number', 'description', '无进展生存期中位数。', 'required', false, 'unit', '月', 'is_business_date', false),
      JSON_OBJECT('key', 'grade3_teae', 'name', '3级及以上TEAE', 'role', 'indicator', 'data_type', 'number', 'description', '3级及以上治疗期间不良事件比例。', 'required', false, 'unit', '%', 'is_business_date', false)
    ),
    'system_columns', JSON_ARRAY(
      JSON_OBJECT('key', 'row_status', 'name', '行状态', 'role', 'system', 'data_type', 'string', 'description', '平台维护的采集状态。', 'required', false, 'unit', NULL, 'is_business_date', false),
      JSON_OBJECT('key', 'updated_at', 'name', '更新时间', 'role', 'system', 'data_type', 'datetime', 'description', '最近一次回写时间。', 'required', false, 'unit', NULL, 'is_business_date', false)
    )
  ),
  JSON_OBJECT(
    'business_date', JSON_OBJECT('column_key', 'biz_date', 'start', '2024', 'end', '2025', 'frequency', 'yearly', 'latest_year_quarterly', false),
    'dimensions', JSON_ARRAY()
  ),
  JSON_ARRAY(
    JSON_OBJECT(
      'id', 'IG-ADC-EFFICACY',
      'name', '疗效指标',
      'indicator_keys', JSON_ARRAY('orr', 'pfs_month'),
      'execution_mode', 'agent',
      'default_agent', 'ai-collection-search',
      'prompt_template', '采集 {{biz_date}} {{drug_name}} {{indication}} 三期疗效指标。',
      'prompt_config', JSON_OBJECT(
        'mode', 'template',
        'query_template', '采集{{biz_date}} {{drug_name}} 在 {{indication}} 三期临床中的 ORR 和 PFS。',
        'background_template', '你是医药数据采集Agent。优先使用 ClinicalTrials、FDA、ASCO/ESMO 摘要。药物={{drug_name}}，适应症={{indication}}，披露年份={{biz_date}}。',
        'placeholder_schema', JSON_ARRAY('drug_name', 'indication', 'biz_date'),
        'output_constraints', 'ORR 使用百分比数值，PFS 使用月。',
        'last_edited_at', '2026-04-29T10:20:00+08:00'
      ),
      'description', '采集疗效指标。',
      'priority', 10,
      'timeout_seconds', 900,
      'source_preference', JSON_ARRAY('ClinicalTrials', 'FDA', '学术会议摘要')
    ),
    JSON_OBJECT(
      'id', 'IG-ADC-SAFETY',
      'name', '安全性指标',
      'indicator_keys', JSON_ARRAY('grade3_teae'),
      'execution_mode', 'agent',
      'default_agent', 'ai-collection-search',
      'prompt_template', '采集 {{biz_date}} {{drug_name}} {{indication}} 三期安全性指标。',
      'prompt_config', JSON_OBJECT(
        'mode', 'template',
        'query_template', '采集{{biz_date}} {{drug_name}} 在 {{indication}} 三期临床中的3级及以上TEAE比例。',
        'background_template', '你是医药安全性数据采集Agent。药物={{drug_name}}，适应症={{indication}}，披露年份={{biz_date}}。',
        'placeholder_schema', JSON_ARRAY('drug_name', 'indication', 'biz_date'),
        'output_constraints', '无法确认时返回 null。',
        'last_edited_at', '2026-04-29T10:25:00+08:00'
      ),
      'description', '采集安全性指标。',
      'priority', 20,
      'timeout_seconds', 900,
      'source_preference', JSON_ARRAY('ClinicalTrials', 'FDA')
    )
  ),
  JSON_ARRAY(),
  'business_date',
  'full_snapshot',
  'active',
  2,
  NOW(),
  NOW()
);

INSERT INTO wide_table_rows (
  wide_table_id, row_id, sort_order, requirement_id, schema_version, plan_version, row_status,
  dimension_values_json, business_date, row_binding_key, indicator_values_json, system_values_json
) VALUES
(
  'WT-AD-L4', 1, 1, 'REQ-AD-L4-OPS', 1, 1, 'completed',
  JSON_OBJECT('company', '百度Apollo', 'city', '北京'),
  '2024-12',
  '2024-12::city=北京|company=百度Apollo',
  JSON_OBJECT(
    'autonomous_mileage_km', JSON_OBJECT('value', 1200000, 'value_description', '示例值：公开材料披露口径，非真实生产数据。', 'data_source', '公司安全报告', 'source_link', 'https://apollo.auto/', 'quote_text', '示例引用：北京自动驾驶运营里程披露。', 'confidence', 0.82),
    'fleet_size', JSON_OBJECT('value', 300, 'value_description', '示例值：运营车辆规模。', 'data_source', '公司官网', 'source_link', 'https://apollo.auto/', 'quote_text', '示例引用：运营车队规模披露。', 'confidence', 0.78),
    'incident_rate', JSON_OBJECT('value', NULL, 'value_description', '未找到可验证的百万公里事故率口径。', 'data_source', NULL, 'source_link', NULL, 'quote_text', NULL, 'confidence', 0.20)
  ),
  JSON_OBJECT('last_task_id', 'FT-TG-AD-L4-202412-OPS-R1', 'updated_at', '2026-04-29T10:30:00+08:00')
),
(
  'WT-AD-L4', 2, 2, 'REQ-AD-L4-OPS', 1, 1, 'running',
  JSON_OBJECT('company', '小马智行', 'city', '北京'),
  '2024-12',
  '2024-12::city=北京|company=小马智行',
  JSON_OBJECT(),
  JSON_OBJECT('last_task_id', 'FT-TG-AD-L4-202412-OPS-R2')
),
(
  'WT-AD-L4', 3, 3, 'REQ-AD-L4-OPS', 1, 1, 'initialized',
  JSON_OBJECT('company', 'Waymo', 'city', '旧金山'),
  '2025-01',
  '2025-01::city=旧金山|company=Waymo',
  JSON_OBJECT(),
  JSON_OBJECT()
),
(
  'WT-AD-L4', 4, 4, 'REQ-AD-L4-OPS', 1, 1, 'initialized',
  JSON_OBJECT('company', '小马智行', 'city', '广州'),
  '2025-01',
  '2025-01::city=广州|company=小马智行',
  JSON_OBJECT(),
  JSON_OBJECT()
),
(
  'WT-AD-CITY-DRAFT', 1, 1, 'REQ-AD-L4-DRAFT', 1, 1, 'initialized',
  JSON_OBJECT('company', '百度Apollo', 'city', '武汉'),
  '2025-01',
  '2025-01::city=武汉|company=百度Apollo',
  JSON_OBJECT(),
  JSON_OBJECT()
),
(
  'WT-AD-CITY-DRAFT', 2, 2, 'REQ-AD-L4-DRAFT', 1, 1, 'initialized',
  JSON_OBJECT('company', '小马智行', 'city', '广州'),
  '2025-01',
  '2025-01::city=广州|company=小马智行',
  JSON_OBJECT(),
  JSON_OBJECT()
),
(
  'WT-PHARMA-ADC', 1, 1, 'REQ-PHARMA-ADC', 1, 1, 'initialized',
  JSON_OBJECT('drug_name', 'DS-8201', 'indication', 'HER2阳性乳腺癌'),
  '2024',
  '2024::drug_name=DS-8201|indication=HER2阳性乳腺癌',
  JSON_OBJECT(),
  JSON_OBJECT()
),
(
  'WT-PHARMA-ADC', 2, 2, 'REQ-PHARMA-ADC', 1, 1, 'initialized',
  JSON_OBJECT('drug_name', 'SKB264', 'indication', '三阴性乳腺癌'),
  '2025',
  '2025::drug_name=SKB264|indication=三阴性乳腺癌',
  JSON_OBJECT(),
  JSON_OBJECT()
);

INSERT INTO collection_batches (
  id, sort_order, requirement_id, wide_table_id, snapshot_at, snapshot_label, coverage_mode,
  semantic_time_axis, status, is_current, plan_version, triggered_by,
  start_business_date, end_business_date, created_at, updated_at
) VALUES
(
  'BATCH-AD-L4-202412',
  1,
  'REQ-AD-L4-OPS',
  'WT-AD-L4',
  '2026-04-29 10:30:00',
  '2024-12 回填批次',
  'incremental_by_business_date',
  'business_date',
  'running',
  1,
  1,
  'manual',
  '2024-12',
  '2024-12',
  NOW(),
  NOW()
);

INSERT INTO task_groups (
  id, sort_order, requirement_id, wide_table_id, batch_id, business_date, source_type, status,
  schedule_rule_id, backfill_request_id, plan_version, group_kind, partition_type, partition_key,
  partition_label, total_tasks, completed_tasks, failed_tasks, triggered_by, created_at, updated_at
) VALUES
(
  'TG-AD-L4-202412-OPS',
  1,
  'REQ-AD-L4-OPS',
  'WT-AD-L4',
  'BATCH-AD-L4-202412',
  '2024-12',
  'backfill',
  'running',
  NULL,
  NULL,
  1,
  'baseline',
  'business_date',
  'IG-AD-L4-OPS',
  '2024-12 运营指标',
  2,
  1,
  0,
  'manual',
  NOW(),
  NOW()
),
(
  'TG-AD-L4-202412-SAFETY',
  2,
  'REQ-AD-L4-OPS',
  'WT-AD-L4',
  'BATCH-AD-L4-202412',
  '2024-12',
  'backfill',
  'pending',
  NULL,
  NULL,
  1,
  'baseline',
  'business_date',
  'IG-AD-L4-SAFETY',
  '2024-12 安全指标',
  2,
  0,
  0,
  'manual',
  NOW(),
  NOW()
),
(
  'TG-AD-L4-202501-OPS',
  3,
  'REQ-AD-L4-OPS',
  'WT-AD-L4',
  NULL,
  '2025-01',
  'scheduled',
  'pending',
  'SR-AD-L4-MONTHLY',
  NULL,
  1,
  'baseline',
  'business_date',
  'IG-AD-L4-OPS',
  '2025-01 运营指标',
  2,
  0,
  0,
  'schedule',
  NOW(),
  NOW()
),
(
  'TG-PHARMA-ADC-EFFICACY',
  4,
  'REQ-PHARMA-ADC',
  'WT-PHARMA-ADC',
  NULL,
  NULL,
  'manual',
  'pending',
  NULL,
  NULL,
  1,
  'baseline',
  'full_table',
  'IG-ADC-EFFICACY',
  '疗效指标',
  2,
  0,
  0,
  'manual',
  NOW(),
  NOW()
);

INSERT INTO fetch_tasks (
  id, sort_order, requirement_id, wide_table_id, task_group_id, batch_id, row_id,
  indicator_group_id, indicator_group_name, name, schema_version, execution_mode,
  indicator_keys_json, dimension_values_json, business_date, status, can_rerun,
  invalidated_reason, owner, confidence, plan_version, row_binding_key, created_at, updated_at
) VALUES
(
  'FT-TG-AD-L4-202412-OPS-R1',
  1,
  'REQ-AD-L4-OPS',
  'WT-AD-L4',
  'TG-AD-L4-202412-OPS',
  'BATCH-AD-L4-202412',
  1,
  'IG-AD-L4-OPS',
  '运营指标',
  '百度Apollo 北京 2024-12 运营指标',
  1,
  'normal',
  JSON_ARRAY('autonomous_mileage_km', 'fleet_size'),
  JSON_OBJECT('company', '百度Apollo', 'city', '北京'),
  '2024-12',
  'completed',
  1,
  NULL,
  'system',
  0.82,
  1,
  '2024-12::city=北京|company=百度Apollo',
  NOW(),
  NOW()
),
(
  'FT-TG-AD-L4-202412-OPS-R2',
  2,
  'REQ-AD-L4-OPS',
  'WT-AD-L4',
  'TG-AD-L4-202412-OPS',
  'BATCH-AD-L4-202412',
  2,
  'IG-AD-L4-OPS',
  '运营指标',
  '小马智行 北京 2024-12 运营指标',
  1,
  'normal',
  JSON_ARRAY('autonomous_mileage_km', 'fleet_size'),
  JSON_OBJECT('company', '小马智行', 'city', '北京'),
  '2024-12',
  'running',
  1,
  NULL,
  'system',
  NULL,
  1,
  '2024-12::city=北京|company=小马智行',
  NOW(),
  NOW()
),
(
  'FT-TG-AD-L4-202412-SAFETY-R1',
  3,
  'REQ-AD-L4-OPS',
  'WT-AD-L4',
  'TG-AD-L4-202412-SAFETY',
  'BATCH-AD-L4-202412',
  1,
  'IG-AD-L4-SAFETY',
  '安全指标',
  '百度Apollo 北京 2024-12 安全指标',
  1,
  'normal',
  JSON_ARRAY('incident_rate'),
  JSON_OBJECT('company', '百度Apollo', 'city', '北京'),
  '2024-12',
  'pending',
  1,
  NULL,
  'system',
  NULL,
  1,
  '2024-12::city=北京|company=百度Apollo',
  NOW(),
  NOW()
),
(
  'FT-TG-AD-L4-202501-OPS-R3',
  4,
  'REQ-AD-L4-OPS',
  'WT-AD-L4',
  'TG-AD-L4-202501-OPS',
  NULL,
  3,
  'IG-AD-L4-OPS',
  '运营指标',
  'Waymo 旧金山 2025-01 运营指标',
  1,
  'normal',
  JSON_ARRAY('autonomous_mileage_km', 'fleet_size'),
  JSON_OBJECT('company', 'Waymo', 'city', '旧金山'),
  '2025-01',
  'pending',
  1,
  NULL,
  'system',
  NULL,
  1,
  '2025-01::city=旧金山|company=Waymo',
  NOW(),
  NOW()
),
(
  'FT-TG-PHARMA-ADC-EFFICACY-R1',
  5,
  'REQ-PHARMA-ADC',
  'WT-PHARMA-ADC',
  'TG-PHARMA-ADC-EFFICACY',
  NULL,
  1,
  'IG-ADC-EFFICACY',
  '疗效指标',
  'DS-8201 HER2阳性乳腺癌 2024 疗效指标',
  1,
  'normal',
  JSON_ARRAY('orr', 'pfs_month'),
  JSON_OBJECT('drug_name', 'DS-8201', 'indication', 'HER2阳性乳腺癌'),
  '2024',
  'pending',
  1,
  NULL,
  'system',
  NULL,
  1,
  '2024::drug_name=DS-8201|indication=HER2阳性乳腺癌',
  NOW(),
  NOW()
);

INSERT INTO retrieval_tasks (
  id, sort_order, parent_task_id, wide_table_id, row_id, name, indicator_key, query, status, confidence, narrow_row_json
) VALUES
(
  'RT-AD-L4-R1-MILEAGE',
  1,
  'FT-TG-AD-L4-202412-OPS-R1',
  'WT-AD-L4',
  1,
  '自动驾驶里程检索',
  'autonomous_mileage_km',
  '采集2024-12 北京 百度Apollo L4自动驾驶里程。',
  'completed',
  0.82,
  JSON_OBJECT(
    'wide_table_id', 'WT-AD-L4',
    'row_id', 1,
    'dimension_values', JSON_OBJECT('company', '百度Apollo', 'city', '北京'),
    'business_date', '2024-12',
    'indicator_key', 'autonomous_mileage_km',
    'result', JSON_OBJECT('value', 1200000, 'data_source', '公司安全报告', 'source_link', 'https://apollo.auto/')
  )
),
(
  'RT-AD-L4-R2-MILEAGE',
  2,
  'FT-TG-AD-L4-202412-OPS-R2',
  'WT-AD-L4',
  2,
  '自动驾驶里程检索',
  'autonomous_mileage_km',
  '采集2024-12 北京 小马智行 L4自动驾驶里程。',
  'running',
  0.00,
  JSON_OBJECT(
    'wide_table_id', 'WT-AD-L4',
    'row_id', 2,
    'dimension_values', JSON_OBJECT('company', '小马智行', 'city', '北京'),
    'business_date', '2024-12',
    'indicator_key', 'autonomous_mileage_km'
  )
);

INSERT INTO execution_records (
  id, sort_order, task_id, trigger_type, status, started_at, ended_at, operator, output_ref, log_ref
) VALUES
(
  'RUN-AD-L4-R1-OPS',
  1,
  'FT-TG-AD-L4-202412-OPS-R1',
  'manual',
  'completed',
  '2026-04-29 10:15:00',
  '2026-04-29 10:30:00',
  'system',
  'artifact://tasks/FT-TG-AD-L4-202412-OPS-R1/result.json',
  'log://tasks/FT-TG-AD-L4-202412-OPS-R1'
),
(
  'RUN-AD-L4-R2-OPS',
  2,
  'FT-TG-AD-L4-202412-OPS-R2',
  'manual',
  'running',
  '2026-04-29 10:35:00',
  NULL,
  'system',
  NULL,
  'log://tasks/FT-TG-AD-L4-202412-OPS-R2'
);

INSERT INTO knowledge_bases (id, name, description, document_count, status, last_updated) VALUES
('kb_autodrive_industry', '自动驾驶行业知识库', '自动驾驶监管政策、安全报告、公司披露和行业研究资料。', 128, 'ready', '2026-04-29 09:00:00'),
('kb_pharma_reports', '医药临床资料库', '临床试验登记、监管文件、学术会议摘要和公司公告资料。', 96, 'ready', '2026-04-29 09:10:00');

INSERT INTO preprocess_rules (
  id, name, source, enabled, category, expression, sample_issue, indicator_bindings_json, filling_config_json
) VALUES
('PR-NUMERIC-UNIT', '数值与单位拆分', 'platform', 1, 'format_fix', 'split_number_and_unit(value)', '指标中混有 “120万公里” 等文本。', JSON_ARRAY('autonomous_mileage_km', 'fleet_size', 'orr', 'pfs_month'), NULL),
('PR-NULL-POLICY', '缺失语义归一为 NULL', 'platform', 1, 'null_fix', 'map_unknown_to_null(value)', '未披露、N/A、无公开资料应统一为空值。', JSON_ARRAY('incident_rate', 'grade3_teae'), NULL);

INSERT INTO audit_rules (
  id, name, mode, scenario_rigour, condition_expr, action_text, enabled
) VALUES
('AR-SOURCE-REQUIRED', '指标来源必填', 'blocking', 'high', 'indicator.source_link is null and indicator.value is not null', '阻断验收并要求补充来源。', 1),
('AR-BIZ-DATE-CHECK', '业务日期格式检查', 'blocking', 'medium', 'biz_date not match requirement frequency', '提示修正业务日期格式。', 1);

COMMIT;
