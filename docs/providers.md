# 模型接入层与 API 配置说明

状态：规范定稿（P0-3 实现依据）｜ 关联：PLAN.md 5.2、docs/schema.sql

## 1. 适配层架构

```
domain/provider/ModelProvider (接口)
  ├─ generate(ChatRequest): String            同步（裁判/提取等内部调用）
  └─ stream(ChatRequest, onChunk): String     流式（聊天主路径）

data/provider/
  ├─ OpenAiCompatProvider   ← OpenAI / DeepSeek / Moonshot / 智谱 / 通义 / NIM / OpenRouter
  │                           （统一 /v1/chat/completions + SSE；base_url 可改）
  ├─ GeminiProvider         ← generateContent / streamGenerateContent
  ├─ AnthropicProvider      ← /v1/messages + SSE（x-api-key、anthropic-version）
  └─ CustomProvider         ← 用户自定义请求模板（占位符 {{messages}} {{model}} {{params}}）
data/provider/ModelRouter   ← 会话/角色/Agent/任务级选择 + 主/备故障切换
```

原则：**协议差异封装在 Provider 内**，domain 只见统一 ChatRequest/ChatChunk。
新增供应商 = 新增一个 Provider 实现或一条 Custom 模板，不改调度/上下文代码。

## 2. 供应商配置（providers 表）

| 字段 | 说明 |
|---|---|
| protocol | openai_compat / gemini / anthropic / custom |
| base_url | 如 https://api.openai.com/v1、https://api.deepseek.com/v1 |
| api_key_enc | **Android Keystore AES-GCM 密文**；明文绝不落库/日志/导出 |
| timeout_ms / max_retries / concurrency | 超时、重试（指数退避）、并发上限 |
| headers_json / extra_params_json | 自定义请求头与附加参数（如 reasoning_effort） |
| enabled | 停用后路由跳过 |

模型配置（model_configs 表）：provider + model 名 + 参数（temp/top_p/max_tokens/stop/推理强度）
+ **capabilities_json 可手动修正**（上下文长度/最大输出/流式/工具/视觉/结构化输出/缓存），
不依赖模型名猜测。

## 3. 路由规则（ModelRouter）

优先级：任务级 > Agent 级 > 角色级 > 会话级 > 供应商默认。
失败切换：主模型连续失败（超时/5xx/网络）→ 自动切 fallback_config_id → 仍失败则产出错误消息节点（可重试），**不静默丢弃**。
每次实际调用记录：使用的 provider/model/耗时/token 估算 → 设置页「调用历史」可查（证明模型配置真实生效）。

## 4. 流式与停止

- SSE 逐 chunk 回调 → UI 增量渲染；停止生成 = 取消协程 + 关闭连接，已收内容保留为消息版本。
- 中断的生成保存为 `source=ai_generation, metadata.partial=true`，可被「继续生成」或「重新生成」覆盖。

## 5. Key 安全

- 录入：Keystore 主密钥加密后存 api_key_enc；界面只显前 4 后 4 位。
- 导出/备份：默认**排除** api_key_enc；用户显式勾选「含密钥备份」时二次确认并警告。
- 日志：任何日志/崩溃报告不输出 key 与完整请求头。

## 6. 连通性测试（设置页「测试」按钮的真实行为）

对选中供应商发送一条最小请求（`ping`，max_tokens=1，内容为固定探测文本），
展示：HTTP 状态、首 token 延迟、总耗时、返回文本片段。失败展示错误分类（网络/认证/配额/协议）。
**测试通过记录写入调用历史**，作为 P0 验收证据。

## 7. 验收口径（P0-3）

1. 用户提供一个真实 API Key → 连通性测试通过 → 聊天页真实流式对话（真机截图+调用历史佐证）。
2. 两个供应商各建一个模型配置，会话分别指定 → 调用历史显示实际请求走了对应供应商。
3. 主模型停用 → 自动切备用 → 对话不中断（错误节点不出现）。
4. 导出备份文件 grep 不到明文 key。