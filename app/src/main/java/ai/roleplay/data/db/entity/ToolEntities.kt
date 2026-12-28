package ai.roleplay.data.db.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

// ================= 工具生态（T-CONFARCH，schema v10） =================

/**
 * 应用级工具服务配置（kind 区分服务类型）。
 * 形态照 providers 表：baseUrl + apiKeyEnc（SecretCipher 加密）+ 请求/解析模板。
 * 一期只有 search；mcp/code_exec/vision/image_gen 为二期预留枚举。
 */
@Entity(tableName = "tool_services", indices = [Index("kind")])
data class ToolServiceEntity(
    @PrimaryKey val id: String,
    /** search | mcp | code_exec | vision | image_gen | tts | embedding */
    val kind: String,
    val name: String,
    val baseUrl: String = "",
    /** SecretCipher 加密后的 API Key；null=无需 Key。 */
    val apiKeyEnc: String? = null,
    /** 认证方式：header_bearer | header_x_key | query_param | none。 */
    val authMode: String = "header_bearer",
    /** 请求模板 JSON：{"method":"GET","path":"/search","headers":{},"queryTemplate":"?q={query}&key={key}","bodyTemplate":null}。 */
    val requestTemplateJson: String = "{}",
    /** 响应解析规则 JSON：{"resultsPath":"$.web.results","titlePath":"$.title","urlPath":"$.url","snippetPath":"$.content"}（JsonPath 简写）。 */
    val responseParseJson: String = "{}",
    val maxResults: Int = 5,
    val timeoutMs: Long = 15000,
    val enabled: Boolean = true,
    /** 全局优先级（小者先，用于备用服务排序）。 */
    val sortOrder: Int = 0,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
)

/**
 * 工具调用审计与状态机载体（tool_runs）。
 * 状态：pending→confirming→running→success|failed|cancelled|timeout。
 */
@Entity(tableName = "tool_runs", indices = [Index("conversationId"), Index("createdAt")])
data class ToolRunEntity(
    @PrimaryKey val id: String,
    val conversationId: String?,
    val messageId: String?,
    val serviceId: String?,
    /** search | mcp | code_exec | vision | image_gen | ... */
    val kind: String,
    /** 模型请求的工具名或服务名（展示用）。 */
    val toolName: String,
    /** 入参 JSON（已校验/脱敏后）。 */
    val argsJson: String = "{}",
    /** pending|confirming|running|success|failed|cancelled|timeout。 */
    val status: String = "pending",
    /** 结果摘要 JSON（截断存储，防膨胀）。 */
    val resultJson: String? = null,
    val error: String? = null,
    val durationMs: Long = 0,
    val createdAt: Long = 0,
    val finishedAt: Long? = null,
    /** A-3/v13：关联 Agent run（W2 工具循环写入；手动注入场景为 null）。 */
    val runId: String? = null,
    /** A-3/v13：关联 run 步骤。 */
    val stepId: String? = null,
)

/**
 * 应用级默认值（单行表，id 恒为 "default"）。
 * 存默认生成参数 JSON + 默认服务选择 + 默认工具策略。
 */
@Entity(tableName = "app_defaults")
data class AppDefaultsEntity(
    @PrimaryKey val id: String = "default",
    /** 默认生成参数 JSON：{"temperature":null,"topP":null,"maxTokens":null,...}（null=不覆盖）。 */
    val generationParamsJson: String = "{}",
    /** 默认搜索服务 id（null=未配置）。 */
    val defaultSearchServiceId: String? = null,
    /** 默认工具策略 JSON：{"searchEnabled":false,"requireConfirm":true,"maxResults":5}。 */
    val toolPolicyJson: String = "{}",
    val updatedAt: Long = 0,
)