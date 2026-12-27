package ai.roleplay.data.db.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 每轮生成统计（docs/providers.md §8）。
 * providerName/vendor 为冗余快照，供应商删除后统计仍可读。
 */
@Entity(
    tableName = "generation_stats",
    indices = [Index("conversationId"), Index("createdAt")],
)
data class GenerationStatsEntity(
    @PrimaryKey val id: String,
    val conversationId: String?,
    val messageId: String?,
    val providerId: String,
    val providerName: String,
    /** 模型厂商：模型 id 的 `/` 前缀（如 openai/meta/deepseek-ai），无前缀为「其他」。 */
    val vendor: String,
    val model: String,
    val modelConfigId: String?,
    /** off|low|medium|high|on|default|always */
    val reasoningLevel: String,
    val promptTokens: Int?,
    val completionTokens: Int?,
    val reasoningTokens: Int?,
    val totalTokens: Int?,
    val durationMs: Long,
    val firstTokenMs: Long?,
    val tokensPerSec: Double?,
    val createdAt: Long,
    /** 错误分类（null=成功行）：网络|认证|配额|参数|服务端|解析|其他 */
    val errorCategory: String? = null,
    val errorMessage: String? = null,
)