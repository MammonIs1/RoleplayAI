-- RoleplayAI Room Schema v1 参考 DDL（P0-2 实现依据；Room 实体与此一一对应）
-- 原则：内容只存于 message_versions；branch_messages 锁定 (message_id, version_id)；
--       删除一律软删；所有外键 ON DELETE 行为显式声明。

PRAGMA foreign_keys = ON;

-- ============ 会话 ============
CREATE TABLE conversations (
  id TEXT PRIMARY KEY,                    -- UUID
  title TEXT NOT NULL DEFAULT '',
  mode TEXT NOT NULL,                     -- chat|roleplay|group|arena|custom
  active_branch_id TEXT,                  -- FK branches(id)
  model_config_id TEXT,                   -- FK model_configs(id) 会话级模型
  prompt_preset_id TEXT,                  -- FK prompt_presets(id)
  world_id TEXT,                          -- FK worlds(id) 可空
  archived INTEGER NOT NULL DEFAULT 0,
  tags_json TEXT NOT NULL DEFAULT '[]',
  created_at INTEGER NOT NULL,
  updated_at INTEGER NOT NULL
);

-- ============ 消息与版本 ============
CREATE TABLE messages (
  id TEXT PRIMARY KEY,
  conversation_id TEXT NOT NULL REFERENCES conversations(id) ON DELETE CASCADE,
  speaker_id TEXT,                        -- 角色/Agent id；user 时为 NULL
  speaker_type TEXT NOT NULL,             -- user|character|agent|narrator|judge|system|tool
  created_at INTEGER NOT NULL
);
CREATE INDEX idx_messages_conv ON messages(conversation_id);

CREATE TABLE message_versions (
  id TEXT PRIMARY KEY,
  message_id TEXT NOT NULL REFERENCES messages(id) ON DELETE CASCADE,
  content TEXT NOT NULL,
  content_type TEXT NOT NULL DEFAULT 'text',   -- text|markdown|json|tool_call|error
  metadata_json TEXT NOT NULL DEFAULT '{}',    -- 引用/转发/工具结果等
  source TEXT NOT NULL,                        -- user_input|user_edit|ai_generation|import|insert
  parent_version_id TEXT REFERENCES message_versions(id),
  model_config_id TEXT,                        -- 生成该版本的模型配置
  params_json TEXT,                            -- 生成参数快照
  created_at INTEGER NOT NULL
);
CREATE INDEX idx_versions_msg ON message_versions(message_id);

-- ============ 分支 ============
CREATE TABLE branches (
  id TEXT PRIMARY KEY,
  conversation_id TEXT NOT NULL REFERENCES conversations(id) ON DELETE CASCADE,
  name TEXT NOT NULL DEFAULT '',
  parent_branch_id TEXT REFERENCES branches(id),
  fork_message_id TEXT,                    -- 分叉点消息（可空=从根分叉）
  fork_position INTEGER,
  is_main INTEGER NOT NULL DEFAULT 0,
  created_at INTEGER NOT NULL
);
CREATE INDEX idx_branches_conv ON branches(conversation_id);

-- 分支有效历史：有序 (消息, 锁定版本)
CREATE TABLE branch_messages (
  branch_id TEXT NOT NULL REFERENCES branches(id) ON DELETE CASCADE,
  position INTEGER NOT NULL,
  message_id TEXT NOT NULL REFERENCES messages(id),
  version_id TEXT NOT NULL REFERENCES message_versions(id),
  deleted INTEGER NOT NULL DEFAULT 0,       -- 软删，支持撤销
  inserted_at INTEGER,                      -- 插入时间（区分原始/插入）
  PRIMARY KEY (branch_id, position),
  UNIQUE (branch_id, message_id)
);
CREATE INDEX idx_bm_msg ON branch_messages(message_id);

-- ============ 角色 ============
CREATE TABLE characters (
  id TEXT PRIMARY KEY,
  name TEXT NOT NULL,
  avatar_uri TEXT,
  world_id TEXT REFERENCES worlds(id),
  model_config_id TEXT,                     -- 角色专属模型
  prompt_preset_id TEXT,                    -- 角色专属 Preset（可空）
  prompt_override TEXT,                     -- 角色专属提示词覆盖
  behavior_rules_json TEXT NOT NULL DEFAULT '[]',  -- [{text, enabled, order}]
  visibility_json TEXT NOT NULL DEFAULT '{}',       -- 对其他角色/用户的字段可见性
  gen_params_json TEXT,                     -- 角色专属生成参数覆盖
  created_at INTEGER NOT NULL,
  updated_at INTEGER NOT NULL
);

CREATE TABLE character_fields (
  id TEXT PRIMARY KEY,
  character_id TEXT NOT NULL REFERENCES characters(id) ON DELETE CASCADE,
  field_key TEXT NOT NULL,
  label TEXT NOT NULL,
  field_type TEXT NOT NULL,                 -- text|number|bool|list|json
  value_json TEXT NOT NULL DEFAULT '""',
  sort_order INTEGER NOT NULL DEFAULT 0,
  in_prompt INTEGER NOT NULL DEFAULT 1,     -- 是否参与提示词
  visible_to_others INTEGER NOT NULL DEFAULT 1,
  ai_editable INTEGER NOT NULL DEFAULT 0,   -- 是否允许 AI 修改
  UNIQUE (character_id, field_key)
);

-- ============ 世界 / 世界书 / 世界状态 ============
CREATE TABLE worlds (
  id TEXT PRIMARY KEY,
  name TEXT NOT NULL,
  summary TEXT NOT NULL DEFAULT '',
  fields_json TEXT NOT NULL DEFAULT '{}',   -- 自由字段（用户可增删）
  time_system_json TEXT NOT NULL DEFAULT '{}',
  created_at INTEGER NOT NULL,
  updated_at INTEGER NOT NULL
);

CREATE TABLE worldbook_entries (
  id TEXT PRIMARY KEY,
  world_id TEXT NOT NULL REFERENCES worlds(id) ON DELETE CASCADE,
  category TEXT NOT NULL DEFAULT '',
  title TEXT NOT NULL DEFAULT '',
  content TEXT NOT NULL,
  keywords_json TEXT NOT NULL DEFAULT '[]',
  regex TEXT,
  priority INTEGER NOT NULL DEFAULT 0,
  always_active INTEGER NOT NULL DEFAULT 0,
  activation_conditions_json TEXT NOT NULL DEFAULT '[]',  -- [{type:char_location|event_done|..., params}]
  token_budget INTEGER,                     -- 条目独立预算（可空=不限）
  weight REAL NOT NULL DEFAULT 1.0,
  enabled INTEGER NOT NULL DEFAULT 1,
  recursive INTEGER NOT NULL DEFAULT 0,     -- 递归扫描
  ref_entry_ids_json TEXT NOT NULL DEFAULT '[]',
  sort_order INTEGER NOT NULL DEFAULT 0,
  created_at INTEGER NOT NULL,
  updated_at INTEGER NOT NULL
);
CREATE INDEX idx_wb_world ON worldbook_entries(world_id, enabled, priority);

CREATE TABLE world_states (
  id TEXT PRIMARY KEY,
  world_id TEXT NOT NULL REFERENCES worlds(id) ON DELETE CASCADE,
  scope TEXT NOT NULL DEFAULT 'global',     -- global|conversation:<id>
  state_key TEXT NOT NULL,
  value_json TEXT NOT NULL,
  value_type TEXT NOT NULL DEFAULT 'string',-- string|number|bool|location|time|list
  source TEXT NOT NULL DEFAULT 'manual',    -- manual|rule:<id>|message:<id>
  updated_at INTEGER NOT NULL,
  UNIQUE (world_id, scope, state_key)
);

CREATE TABLE world_state_history (
  id TEXT PRIMARY KEY,
  state_id TEXT NOT NULL REFERENCES world_states(id) ON DELETE CASCADE,
  old_json TEXT,
  new_json TEXT NOT NULL,
  source TEXT NOT NULL,
  source_message_id TEXT,
  created_at INTEGER NOT NULL
);
CREATE INDEX idx_wsh_state ON world_state_history(state_id, created_at);

-- ============ 记忆 ============
CREATE TABLE memories (
  id TEXT PRIMARY KEY,
  scope TEXT NOT NULL,                      -- short|long|private|shared|relationship|plot|fact
  owner_id TEXT,                            -- 角色/Agent id；shared 时为会话 id
  conversation_id TEXT REFERENCES conversations(id),
  world_id TEXT REFERENCES worlds(id),
  fact_class TEXT NOT NULL DEFAULT 'confirmed',  -- confirmed|subjective|inferred|unconfirmed|expired
  content TEXT NOT NULL,
  weight REAL NOT NULL DEFAULT 1.0,
  pinned INTEGER NOT NULL DEFAULT 0,
  source TEXT NOT NULL,                     -- manual|message:<id>|rule:<id>
  subject TEXT,                             -- 冲突检测用（同 owner+subject 谓词）
  predicate TEXT,
  created_at INTEGER NOT NULL,
  updated_at INTEGER NOT NULL,
  expires_at INTEGER
);
CREATE INDEX idx_mem_owner ON memories(owner_id, scope);
CREATE INDEX idx_mem_conv ON memories(conversation_id);

CREATE TABLE memory_events (
  id TEXT PRIMARY KEY,
  memory_id TEXT NOT NULL REFERENCES memories(id) ON DELETE CASCADE,
  action TEXT NOT NULL,                     -- create|update|merge|expire|delete|conflict|restore
  before_json TEXT,
  after_json TEXT,
  source TEXT NOT NULL,
  created_at INTEGER NOT NULL
);
CREATE INDEX idx_me_mem ON memory_events(memory_id, created_at);

-- ============ 关系 ============
CREATE TABLE relationships (
  id TEXT PRIMARY KEY,
  world_id TEXT REFERENCES worlds(id),
  conversation_id TEXT REFERENCES conversations(id),
  from_id TEXT NOT NULL,                    -- 角色 id
  to_id TEXT NOT NULL,                      -- 角色 id（或 user）
  rel_type TEXT NOT NULL DEFAULT 'stranger',-- friend|lover|family|colleague|enemy|partner|rival|stranger|custom
  dims_json TEXT NOT NULL DEFAULT '{}',     -- {intimacy, trust, favor, hostility, dependency, ...自定义}
  stage TEXT NOT NULL DEFAULT '',
  updated_at INTEGER NOT NULL,
  UNIQUE (world_id, conversation_id, from_id, to_id)
);

CREATE TABLE relationship_history (
  id TEXT PRIMARY KEY,
  relationship_id TEXT NOT NULL REFERENCES relationships(id) ON DELETE CASCADE,
  dim TEXT NOT NULL,
  old_value TEXT,
  new_value TEXT NOT NULL,
  evidence TEXT,                            -- 变化依据（消息/事件引用）
  source_message_id TEXT,
  created_at INTEGER NOT NULL
);

-- ============ 场景 / 事件 ============
CREATE TABLE scenes (
  id TEXT PRIMARY KEY,
  world_id TEXT REFERENCES worlds(id),
  conversation_id TEXT REFERENCES conversations(id),
  name TEXT NOT NULL,
  content TEXT NOT NULL DEFAULT '',
  time_ref TEXT,
  status TEXT NOT NULL DEFAULT 'active',
  created_at INTEGER NOT NULL,
  updated_at INTEGER NOT NULL
);

CREATE TABLE events (
  id TEXT PRIMARY KEY,
  world_id TEXT REFERENCES worlds(id),
  conversation_id TEXT REFERENCES conversations(id),
  title TEXT NOT NULL,
  content TEXT NOT NULL DEFAULT '',
  time_ref TEXT,
  status TEXT NOT NULL DEFAULT 'pending',   -- pending|ongoing|done
  participants_json TEXT NOT NULL DEFAULT '[]',
  created_at INTEGER NOT NULL,
  updated_at INTEGER NOT NULL
);

-- ============ 模型 / 供应商 ============
CREATE TABLE providers (
  id TEXT PRIMARY KEY,
  name TEXT NOT NULL,
  base_url TEXT NOT NULL,
  protocol TEXT NOT NULL,                   -- openai_compat|gemini|anthropic|custom
  api_key_enc TEXT,                         -- Keystore AES-GCM 密文（绝不存明文）
  default_model TEXT,
  timeout_ms INTEGER NOT NULL DEFAULT 60000,
  max_retries INTEGER NOT NULL DEFAULT 2,
  concurrency INTEGER NOT NULL DEFAULT 4,
  headers_json TEXT NOT NULL DEFAULT '{}',
  extra_params_json TEXT NOT NULL DEFAULT '{}',
  enabled INTEGER NOT NULL DEFAULT 1,
  created_at INTEGER NOT NULL,
  updated_at INTEGER NOT NULL
);

CREATE TABLE model_configs (
  id TEXT PRIMARY KEY,
  name TEXT NOT NULL DEFAULT '',
  provider_id TEXT NOT NULL REFERENCES providers(id) ON DELETE CASCADE,
  model TEXT NOT NULL,
  params_json TEXT NOT NULL DEFAULT '{}',   -- temp/top_p/max_tokens/stop/reasoning
  capabilities_json TEXT NOT NULL DEFAULT '{}',  -- 可手动修正：context_len/max_out/stream/tools/vision/...
  fallback_config_id TEXT REFERENCES model_configs(id),
  created_at INTEGER NOT NULL
);

-- ============ Agent ============
CREATE TABLE agents (
  id TEXT PRIMARY KEY,
  name TEXT NOT NULL,
  character_id TEXT REFERENCES characters(id),
  role TEXT NOT NULL,                       -- narrator|judge|director|simulator|tool|custom
  prompt TEXT NOT NULL DEFAULT '',
  model_config_id TEXT REFERENCES model_configs(id),
  memory_scope_json TEXT NOT NULL DEFAULT '{}',   -- {private:true, shared:true, ...}
  visibility_json TEXT NOT NULL DEFAULT '{}',     -- 可见消息/角色范围
  tool_ids_json TEXT NOT NULL DEFAULT '[]',
  behavior_rules_json TEXT NOT NULL DEFAULT '[]',
  gen_params_json TEXT,
  scheduling_json TEXT,                     -- Agent 级调度覆盖
  created_at INTEGER NOT NULL
);

-- ============ Prompt 引擎 ============
CREATE TABLE prompt_presets (
  id TEXT PRIMARY KEY,
  name TEXT NOT NULL,
  parent_preset_id TEXT REFERENCES prompt_presets(id),
  version INTEGER NOT NULL DEFAULT 1,
  modules_json TEXT NOT NULL DEFAULT '[]',  -- 有序模块数组（结构见 PLAN.md 5.2）
  created_at INTEGER NOT NULL,
  updated_at INTEGER NOT NULL
);

CREATE TABLE prompt_builds (               -- Prompt Inspector 审计
  id TEXT PRIMARY KEY,
  conversation_id TEXT,
  agent_id TEXT,
  built_at INTEGER NOT NULL,
  total_tokens INTEGER NOT NULL,
  budget_tokens INTEGER NOT NULL,
  modules_json TEXT NOT NULL,              -- [{type, source, priority, tokens, truncated}]
  truncations_json TEXT NOT NULL DEFAULT '[]',
  final_messages_json TEXT NOT NULL        -- 最终发送内容（供 Inspector 查看）
);
CREATE INDEX idx_pb_conv ON prompt_builds(conversation_id, built_at);

-- ============ 设置 ============
CREATE TABLE settings (
  key TEXT PRIMARY KEY,
  value_json TEXT NOT NULL,
  updated_at INTEGER NOT NULL
);