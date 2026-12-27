# 消息系统、精确编辑与历史分支 — 机制规范

状态：规范定稿（P0-2 实现依据）｜ 关联：PLAN.md 第 5 节

## 1. 设计目标

保证「用户决定修改什么，系统就只修改什么」。消息内容、消息版本、分支、上下文构建、
AI 生成任务、记忆/世界状态五者彻底分离，任何编辑操作不得波及其余数据。

## 2. 数据模型

```
conversations
  id PK, title, mode, active_branch_id FK, model_config_id FK?, prompt_preset_id FK?,
  archived INT, tags_json, created_at, updated_at

messages                      -- 发言者身份，不含内容
  id PK, conversation_id FK, speaker_id, speaker_type, created_at

message_versions              -- 内容只存在于版本
  id PK, message_id FK, content, content_type, metadata_json,
  source,                     -- user_input | user_edit | ai_generation | import | insert
  parent_version_id FK?,      -- 版本链
  model_config_id FK?, params_json, created_at

branches
  id PK, conversation_id FK, name, parent_branch_id FK?, fork_message_id FK?,
  fork_position INT?, is_main INT, created_at

branch_messages               -- 分支 = 有序(消息, 锁定版本)序列
  branch_id FK, position INT, message_id FK, version_id FK,
  deleted INT DEFAULT 0,      -- 软删，支持撤销
  UNIQUE(branch_id, position), INDEX(branch_id, message_id)
```

### 不变量（实现与测试共同遵守）
1. **内容单一来源**：messages 表无 content 列；渲染与上下文一律读 branch_messages 锁定的 version。
2. **编辑 = 新版本 + 改 pin**：仅 `INSERT message_versions` + `UPDATE branch_messages SET version_id` 一行；其余行零写入；零模型调用。
3. **上下文只读**：ContextBuilder 只查询，不写 messages/versions/branches。
4. **分支隔离**：branch_messages 按 branch_id 独立；同一消息在不同分支可锁定不同版本。
5. **生成事务独立**：AI 生成写新版本是独立事务；编辑保存成功不代表生成启动。
6. **记忆/世界状态不自动联动**：编辑不触发任何记忆、关系、世界状态写入；显式重算须先展示影响预览。

## 3. 操作语义

| 操作 | 写入 | 模型调用 | 其他消息 |
|---|---|---|---|
| 保存编辑 | 新版本 + 当前分支 pin | 否 | 不变 |
| 从此处继续 | 新分支(复制 ≤fork 点) + 切换 active_branch | 仅用户点「生成」后 | 原分支不变 |
| 重新生成指定回复 | 该 AI 消息新版本 + pin（可选先建分支） | 是（显式） | 不变 |
| 插入消息 | branch_messages 增行(position 重排) | 否 | 不变 |
| 删除消息 | 软删标记 | 否 | 不变；支持撤销 |
| 切换版本 | 更新 pin 到历史版本 | 否 | 不变 |
| 创建/切换/重命名/删除分支 | branches/branch_messages | 否 | 原分支不变 |
| 设为主线 | is_main 标记迁移 | 否 | 不变 |

## 4. 上下文构建（ContextBuilder）

```
build(conversation, agent?, budget):
  1. 取 active_branch 的 branch_messages（deleted=0，position 升序）
  2. 逐条加载锁定版本内容
  3. 按 agent 可见性过滤（visibility 规则：消息级/角色级）
  4. PromptEngine 组装模块（系统/角色卡/行为规则/世界书/记忆/关系/场景/历史）
  5. Token 预算裁剪（按模块优先级；记录截断事件）
  6. 产出 ChatRequest + prompt_builds 审计行
  ※ 全程只读；不修改任何消息数据
```

## 5. 验收测试矩阵（任务书 8.9 + 扩展）

| # | 测试 | 断言 |
|---|---|---|
| T1 | 单条消息编辑 | 修改第 1 条用户消息后，其余所有消息的 content/version_id/pin 逐字节不变 |
| T2 | 局部内容编辑 | 只改一个词，其他文字不变（diff 仅目标消息） |
| T3 | 上下文同步 | 编辑后构建上下文，请求历史使用新版本内容；旧版本不再出现 |
| T4 | 不自动调用模型 | 仅保存编辑，ModelProvider 调用计数 = 0 |
| T5 | 重新生成隔离 | 重新生成指定 AI 回复，其余消息 pin 与内容不变；旧版本保留 |
| T6 | 分支保护 | 编辑历史后创建新分支，原分支全部行（含 pin）不变 |
| T7 | 插入不触发 | 插入消息后模型调用计数 = 0；后续生成使用含新消息的上下文 |
| T8 | 删除可撤销 | 软删后撤销，分支序列与内容完全恢复 |
| T9 | 版本切换 | pin 切换后上下文使用所选版本；全部版本保留 |
| T10 | 编辑不联动记忆 | 编辑前后 memories/world_states 行数与内容不变 |

测试形态：JVM 单元测试（domain 纯 Kotlin + Room in-memory），P0-2 全绿为进入 P1 的硬门槛。

## 6. 导出/备份语义

导出包含 messages、message_versions（全版本链）、branches、branch_messages；
导入校验版本链完整性（parent_version_id 闭环、pin 指向存在的版本）；损坏数据拒收并报告。