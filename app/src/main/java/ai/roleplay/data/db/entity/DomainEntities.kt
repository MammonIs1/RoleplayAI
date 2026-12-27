package ai.roleplay.data.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

// ================= 角色 =================

@Entity(tableName = "characters")
data class CharacterEntity(
    @PrimaryKey val id: String,
    val name: String,
    val avatarUri: String?,
    val worldId: String?,
    val modelConfigId: String?,
    val promptPresetId: String?,
    val promptOverride: String?,
    /** 批次2 T-GREET：开场白（新会话自动作为首条 AI 消息）。 */
    val greeting: String? = null,
    val behaviorRulesJson: String = "[]",
    val visibilityJson: String = "{}",
    val genParamsJson: String = "{}",
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
)

@Entity(
    tableName = "character_fields",
    foreignKeys = [
        ForeignKey(entity = CharacterEntity::class, parentColumns = ["id"], childColumns = ["characterId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index(value = ["characterId", "fieldKey"], unique = true)],
)
data class CharacterFieldEntity(
    @PrimaryKey val id: String,
    val characterId: String,
    val fieldKey: String,
    val label: String,
    val fieldType: String,          // text|number|bool|list|json
    val valueJson: String = "\"\"",
    val sortOrder: Int = 0,
    val inPrompt: Boolean = true,
    val visibleToOthers: Boolean = true,
    val aiEditable: Boolean = false,
)

// ================= 世界 / 世界书 / 状态 =================

@Entity(tableName = "worlds")
data class WorldEntity(
    @PrimaryKey val id: String,
    val name: String,
    val summary: String = "",
    val fieldsJson: String = "{}",
    val timeSystemJson: String = "{}",
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
)

@Entity(
    tableName = "worldbook_entries",
    foreignKeys = [
        ForeignKey(entity = WorldEntity::class, parentColumns = ["id"], childColumns = ["worldId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("worldId")],
)
data class WorldbookEntryEntity(
    @PrimaryKey val id: String,
    val worldId: String,
    val category: String = "",
    val title: String = "",
    val content: String,
    val keywordsJson: String = "[]",
    val regex: String? = null,
    val priority: Int = 0,
    val alwaysActive: Boolean = false,
    val activationConditionsJson: String = "[]",
    val tokenBudget: Int? = null,
    val weight: Double = 1.0,
    val enabled: Boolean = true,
    val recursive: Boolean = false,
    val refEntryIdsJson: String = "[]",
    val sortOrder: Int = 0,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
)

@Entity(
    tableName = "world_states",
    foreignKeys = [
        ForeignKey(entity = WorldEntity::class, parentColumns = ["id"], childColumns = ["worldId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index(value = ["worldId", "scope", "stateKey"], unique = true)],
)
data class WorldStateEntity(
    @PrimaryKey val id: String,
    val worldId: String,
    val scope: String = "global",   // global | conversation:<id>
    val stateKey: String,
    val valueJson: String,
    val valueType: String = "string",
    val source: String = "manual",
    val updatedAt: Long = 0,
)

@Entity(
    tableName = "world_state_history",
    foreignKeys = [
        ForeignKey(entity = WorldStateEntity::class, parentColumns = ["id"], childColumns = ["stateId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("stateId")],
)
data class WorldStateHistoryEntity(
    @PrimaryKey val id: String,
    val stateId: String,
    val oldJson: String?,
    val newJson: String,
    val source: String,
    val sourceMessageId: String? = null,
    val createdAt: Long = 0,
)

// ================= 记忆 =================

@Entity(
    tableName = "memories",
    indices = [Index("ownerId"), Index("conversationId")],
)
data class MemoryEntity(
    @PrimaryKey val id: String,
    val scope: String,              // short|long|private|shared|relationship|plot|fact
    val ownerId: String?,
    val conversationId: String?,
    val worldId: String?,
    val factClass: String = "confirmed", // confirmed|subjective|inferred|unconfirmed|expired
    val content: String,
    val weight: Double = 1.0,
    val pinned: Boolean = false,
    val source: String,             // manual|message:<id>|rule:<id>
    val subject: String? = null,
    val predicate: String? = null,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
    val expiresAt: Long? = null,
)

@Entity(
    tableName = "memory_events",
    foreignKeys = [
        ForeignKey(entity = MemoryEntity::class, parentColumns = ["id"], childColumns = ["memoryId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("memoryId")],
)
data class MemoryEventEntity(
    @PrimaryKey val id: String,
    val memoryId: String,
    val action: String,             // create|update|merge|expire|delete|conflict|restore
    val beforeJson: String?,
    val afterJson: String?,
    val source: String,
    val createdAt: Long = 0,
)

// ================= 关系 =================

@Entity(
    tableName = "relationships",
    indices = [
        Index(value = ["worldId", "conversationId", "fromId", "toId"], unique = true),
    ],
)
data class RelationshipEntity(
    @PrimaryKey val id: String,
    val worldId: String?,
    val conversationId: String?,
    val fromId: String,
    val toId: String,
    val relType: String = "stranger",
    val dimsJson: String = "{}",
    val stage: String = "",
    val updatedAt: Long = 0,
)

@Entity(
    tableName = "relationship_history",
    foreignKeys = [
        ForeignKey(entity = RelationshipEntity::class, parentColumns = ["id"], childColumns = ["relationshipId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("relationshipId")],
)
data class RelationshipHistoryEntity(
    @PrimaryKey val id: String,
    val relationshipId: String,
    val dim: String,
    val oldValue: String?,
    val newValue: String,
    val evidence: String? = null,
    val sourceMessageId: String? = null,
    val createdAt: Long = 0,
)

// ================= 场景 / 事件 =================

@Entity(tableName = "scenes")
data class SceneEntity(
    @PrimaryKey val id: String,
    val worldId: String? = null,
    val conversationId: String? = null,
    val name: String,
    val content: String = "",
    val timeRef: String? = null,
    val status: String = "active",
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
)

@Entity(tableName = "events")
data class EventEntity(
    @PrimaryKey val id: String,
    val worldId: String? = null,
    val conversationId: String? = null,
    val title: String,
    val content: String = "",
    val timeRef: String? = null,
    val status: String = "pending",   // pending|ongoing|done
    val participantsJson: String = "[]",
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
)

// ================= Agent =================

@Entity(tableName = "agents")
data class AgentEntity(
    @PrimaryKey val id: String,
    val name: String,
    val characterId: String?,
    val role: String,               // character|narrator|judge|director|simulator|tool|custom
    val prompt: String = "",
    val modelConfigId: String?,
    val memoryScopeJson: String = "{}",
    val visibilityJson: String = "{}",
    val toolIdsJson: String = "[]",
    val behaviorRulesJson: String = "[]",
    val genParamsJson: String = "{}",
    val schedulingJson: String? = null,
    val createdAt: Long = 0,
)

// ================= Prompt Preset =================

@Entity(tableName = "prompt_presets")
data class PromptPresetEntity(
    @PrimaryKey val id: String,
    val name: String,
    val parentPresetId: String?,
    val version: Int = 1,
    val modulesJson: String = "[]",
    /** T-CONFARCH D3：预设种类（prompt=提示词模块 / generation=生成参数预设）。 */
    @androidx.room.ColumnInfo(defaultValue = "'prompt'")
    val presetKind: String = "prompt",
    /** generation 预设的模型参数 JSON（prompt 类为 "{}"）。 */
    @androidx.room.ColumnInfo(defaultValue = "'{}'")
    val paramsJson: String = "{}",
    /** generation 预设绑定的模型配置 id（可空=跟随对话）。 */
    val modelConfigId: String? = null,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
)

// ================= 知识库 =================

@Entity(tableName = "knowledge_files")
data class KnowledgeFileEntity(
    @PrimaryKey val id: String,
    val name: String,
    val content: String,
    val enabled: Boolean = true,
    val createdAt: Long = 0,
)

// ================= Prompt Inspector 审计 =================

@Entity(
    tableName = "prompt_builds",
    indices = [Index("conversationId")],
)
data class PromptBuildEntity(
    @PrimaryKey val id: String,
    val conversationId: String?,
    val agentId: String?,
    val builtAt: Long,
    val totalTokens: Int,
    val budgetTokens: Int,
    val modulesJson: String,
    val truncationsJson: String = "[]",
    val finalMessagesJson: String,
)
