package ai.roleplay.data.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** 会话。mode 存枚举 name（ConversationMode）。 */
@Entity(tableName = "conversations")
data class ConversationEntity(
    @PrimaryKey val id: String,
    val title: String,
    val mode: String,
    val activeBranchId: String?,
    val modelConfigId: String? = null,
    val reasoningLevel: String? = null,
    val temperature: Double? = null,
    /** true=已自动生成过标题；用户手动重命名后置 false，永不再自动更新。 */
    @androidx.room.ColumnInfo(defaultValue = "0")
    val titleAuto: Boolean = false,
    @androidx.room.ColumnInfo(defaultValue = "[]")
    val characterIdsJson: String = "[]",
    @androidx.room.ColumnInfo(defaultValue = "fixed")
    val orchestratorPolicy: String = "fixed",
    val promptPresetId: String? = null,
    val archived: Boolean = false,
    /** 批次 T-CONFARCH：对话级扩展设置 JSON（工具开关/逐键参数覆盖/genPresetId 等）。 */
    @androidx.room.ColumnInfo(defaultValue = "{}")
    val settingsJson: String = "{}",
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
)

/** 消息实体：只存发言者身份，不存内容（内容在 message_versions）。 */
@Entity(
    tableName = "messages",
    foreignKeys = [
        ForeignKey(
            entity = ConversationEntity::class,
            parentColumns = ["id"],
            childColumns = ["conversationId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("conversationId")],
)
data class MessageEntity(
    @PrimaryKey val id: String,
    val conversationId: String,
    val speakerId: String?,
    val speakerType: String,
    val createdAt: Long = 0,
)

/** 消息版本：内容唯一来源。编辑=新增行，旧版本保留。 */
@Entity(
    tableName = "message_versions",
    foreignKeys = [
        ForeignKey(
            entity = MessageEntity::class,
            parentColumns = ["id"],
            childColumns = ["messageId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("messageId")],
)
data class MessageVersionEntity(
    @PrimaryKey val id: String,
    val messageId: String,
    val content: String,
    val contentType: String = "text",
    val metadataJson: String = "{}",
    val source: String,
    val parentVersionId: String?,
    val modelConfigId: String? = null,
    val paramsJson: String? = null,
    val createdAt: Long = 0,
)

/** 历史分支。 */
@Entity(
    tableName = "branches",
    foreignKeys = [
        ForeignKey(
            entity = ConversationEntity::class,
            parentColumns = ["id"],
            childColumns = ["conversationId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("conversationId")],
)
data class BranchEntity(
    @PrimaryKey val id: String,
    val conversationId: String,
    val name: String,
    val parentBranchId: String?,
    val forkMessageId: String?,
    val forkPosition: Int? = null,
    val isMain: Boolean = false,
    val createdAt: Long = 0,
)

/**
 * 分支有效历史：有序 (消息, 锁定版本)。
 * 复合主键 (branchId, position)；(branchId, messageId) 唯一——每分支每消息至多一行。
 * 编辑=UPDATE versionId（pinVersion）；插入=position 后移+INSERT；删除=软删标记。
 */
@Entity(
    tableName = "branch_messages",
    primaryKeys = ["branchId", "position"],
    foreignKeys = [
        ForeignKey(
            entity = BranchEntity::class,
            parentColumns = ["id"],
            childColumns = ["branchId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = MessageEntity::class,
            parentColumns = ["id"],
            childColumns = ["messageId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = MessageVersionEntity::class,
            parentColumns = ["id"],
            childColumns = ["versionId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["branchId", "messageId"], unique = true)],
)
data class BranchMessageEntity(
    val branchId: String,
    val position: Int,
    val messageId: String,
    val versionId: String,
    val deleted: Boolean = false,
    val insertedAt: Long? = null,
    /** T-LOCK：锁定关键剧情——上下文裁剪时最高保留优先级。 */
    val locked: Boolean = false,
)
