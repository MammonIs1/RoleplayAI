package ai.roleplay.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import ai.roleplay.data.db.dao.MessageDao
import ai.roleplay.data.db.dao.ProviderDao
import ai.roleplay.data.db.dao.StatsDao
import ai.roleplay.data.db.dao.CharacterDao
import ai.roleplay.data.db.dao.WorldDao
import ai.roleplay.data.db.dao.MemoryDao
import ai.roleplay.data.db.dao.RelationshipDao
import ai.roleplay.data.db.dao.AgentDao
import ai.roleplay.data.db.dao.PromptDao
import ai.roleplay.data.db.dao.KnowledgeDao
import ai.roleplay.data.db.entity.BranchEntity
import ai.roleplay.data.db.entity.BranchMessageEntity
import ai.roleplay.data.db.entity.ConversationEntity
import ai.roleplay.data.db.entity.GenerationStatsEntity
import ai.roleplay.data.db.entity.MessageEntity
import ai.roleplay.data.db.entity.MessageVersionEntity
import ai.roleplay.data.db.entity.ModelConfigEntity
import ai.roleplay.data.db.entity.ProviderEntity
import ai.roleplay.data.db.entity.CharacterEntity
import ai.roleplay.data.db.entity.CharacterFieldEntity
import ai.roleplay.data.db.entity.WorldEntity
import ai.roleplay.data.db.entity.WorldbookEntryEntity
import ai.roleplay.data.db.entity.WorldStateEntity
import ai.roleplay.data.db.entity.WorldStateHistoryEntity
import ai.roleplay.data.db.entity.MemoryEntity
import ai.roleplay.data.db.entity.MemoryEventEntity
import ai.roleplay.data.db.entity.RelationshipEntity
import ai.roleplay.data.db.entity.RelationshipHistoryEntity
import ai.roleplay.data.db.entity.SceneEntity
import ai.roleplay.data.db.entity.EventEntity
import ai.roleplay.data.db.entity.AgentEntity
import ai.roleplay.data.db.entity.PromptPresetEntity
import ai.roleplay.data.db.entity.KnowledgeFileEntity
import ai.roleplay.data.db.entity.PromptBuildEntity
import ai.roleplay.data.db.entity.ToolServiceEntity
import ai.roleplay.data.db.entity.ToolRunEntity
import ai.roleplay.data.db.entity.AppDefaultsEntity
import ai.roleplay.data.db.entity.AgentRunEntity // A-3 v13
import ai.roleplay.data.db.entity.RunStepEntity // A-3 v13
import ai.roleplay.data.db.entity.BindingEntity // N-3b-1 v14
import ai.roleplay.data.db.entity.CitationEntity // N-3b-1 v14

/**
 * 主数据库。消息系统五表 + 供应商/模型配置 + 生成统计。
 * 每个版本以 Migration 递进；手写 SQL 必须与实体推导 schema 完全一致
 * （列默认值仅在实体 @ColumnInfo(defaultValue) 声明时才写；索引名用 Room 规范名）。
 */
@Database(
    entities = [
        ConversationEntity::class,
        MessageEntity::class,
        MessageVersionEntity::class,
        BranchEntity::class,
        BranchMessageEntity::class,
        ProviderEntity::class,
        ModelConfigEntity::class,
        GenerationStatsEntity::class,
        CharacterEntity::class,
        CharacterFieldEntity::class,
        WorldEntity::class,
        WorldbookEntryEntity::class,
        WorldStateEntity::class,
        WorldStateHistoryEntity::class,
        MemoryEntity::class,
        MemoryEventEntity::class,
        RelationshipEntity::class,
        RelationshipHistoryEntity::class,
        SceneEntity::class,
        EventEntity::class,
        AgentEntity::class,
        PromptPresetEntity::class,
        KnowledgeFileEntity::class,
        PromptBuildEntity::class,
        // T-CONFARCH v10：工具生态。
        ToolServiceEntity::class,
        ToolRunEntity::class,
        AppDefaultsEntity::class,
        // A-3 v13 batch-1：W2 Agent Runtime 数据层（specs/02 设计文档）。
        AgentRunEntity::class,
        RunStepEntity::class,
        // N-3b-1 v14：引用/绑定登记（specs/04 设计文档；PART 11/12 登记侧基础设施）。
        CitationEntity::class,
        BindingEntity::class,
    ],
    version = 14,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun messageDao(): MessageDao
    abstract fun providerDao(): ProviderDao
    abstract fun statsDao(): StatsDao
    abstract fun characterDao(): CharacterDao
    abstract fun worldDao(): WorldDao
    abstract fun memoryDao(): MemoryDao
    abstract fun relationshipDao(): RelationshipDao
    abstract fun agentDao(): AgentDao
    abstract fun promptDao(): PromptDao
    abstract fun knowledgeDao(): KnowledgeDao

    abstract fun toolDao(): ai.roleplay.data.db.dao.ToolDao

    abstract fun agentRunDao(): ai.roleplay.data.db.dao.AgentRunDao // A-3 v13
    abstract fun registryDao(): ai.roleplay.data.db.dao.RegistryDao // N-3b-1 v14

    companion object {
        const val NAME = "roleplay.db"

        /** v1→v2：供应商与模型配置表。 */
        val MIGRATE_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE providers (
                        id TEXT PRIMARY KEY NOT NULL,
                        name TEXT NOT NULL,
                        baseUrl TEXT NOT NULL,
                        protocol TEXT NOT NULL,
                        apiKeyEnc TEXT,
                        defaultModel TEXT,
                        timeoutMs INTEGER NOT NULL,
                        maxRetries INTEGER NOT NULL,
                        concurrency INTEGER NOT NULL,
                        headersJson TEXT NOT NULL,
                        extraParamsJson TEXT NOT NULL,
                        enabled INTEGER NOT NULL,
                        createdAt INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE model_configs (
                        id TEXT PRIMARY KEY NOT NULL,
                        name TEXT NOT NULL,
                        providerId TEXT NOT NULL,
                        model TEXT NOT NULL,
                        paramsJson TEXT NOT NULL,
                        capabilitiesJson TEXT NOT NULL,
                        fallbackConfigId TEXT,
                        createdAt INTEGER NOT NULL,
                        FOREIGN KEY (providerId) REFERENCES providers(id) ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX index_model_configs_providerId ON model_configs(providerId)")
                db.execSQL("ALTER TABLE conversations ADD COLUMN modelConfigId TEXT")
            }
        }

        /** v2→v3：模型配置排序字段（实体声明 defaultValue="0"）。 */
        val MIGRATE_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE model_configs ADD COLUMN `sortOrder` INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** v4→v5：会话级温度覆盖。 */
        val MIGRATE_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE conversations ADD COLUMN temperature REAL")
            }
        }

        /** v6→v7：会话标题自动生成标记（实体声明 defaultValue="0"）。 */
        val MIGRATE_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE conversations ADD COLUMN `titleAuto` INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** v7→v8：角色/世界/记忆/关系/场景/事件/Agent/Preset/知识库全量表（docs/schema.sql v8 段）。 */
        val MIGRATE_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS characters (id TEXT PRIMARY KEY NOT NULL, name TEXT NOT NULL, avatarUri TEXT, worldId TEXT, modelConfigId TEXT, promptPresetId TEXT, promptOverride TEXT, behaviorRulesJson TEXT NOT NULL, visibilityJson TEXT NOT NULL, genParamsJson TEXT NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE IF NOT EXISTS character_fields (id TEXT PRIMARY KEY NOT NULL, characterId TEXT NOT NULL, fieldKey TEXT NOT NULL, label TEXT NOT NULL, fieldType TEXT NOT NULL, valueJson TEXT NOT NULL, sortOrder INTEGER NOT NULL, inPrompt INTEGER NOT NULL, visibleToOthers INTEGER NOT NULL, aiEditable INTEGER NOT NULL, FOREIGN KEY(characterId) REFERENCES characters(id) ON DELETE CASCADE)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_character_fields_characterId_fieldKey ON character_fields(characterId, fieldKey)")
                db.execSQL("CREATE TABLE IF NOT EXISTS worlds (id TEXT PRIMARY KEY NOT NULL, name TEXT NOT NULL, summary TEXT NOT NULL, fieldsJson TEXT NOT NULL, timeSystemJson TEXT NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE IF NOT EXISTS worldbook_entries (id TEXT PRIMARY KEY NOT NULL, worldId TEXT NOT NULL, category TEXT NOT NULL, title TEXT NOT NULL, content TEXT NOT NULL, keywordsJson TEXT NOT NULL, regex TEXT, priority INTEGER NOT NULL, alwaysActive INTEGER NOT NULL, activationConditionsJson TEXT NOT NULL, tokenBudget INTEGER, weight REAL NOT NULL, enabled INTEGER NOT NULL, recursive INTEGER NOT NULL, refEntryIdsJson TEXT NOT NULL, sortOrder INTEGER NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, FOREIGN KEY(worldId) REFERENCES worlds(id) ON DELETE CASCADE)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_worldbook_entries_worldId ON worldbook_entries(worldId)")
                db.execSQL("CREATE TABLE IF NOT EXISTS world_states (id TEXT PRIMARY KEY NOT NULL, worldId TEXT NOT NULL, scope TEXT NOT NULL, stateKey TEXT NOT NULL, valueJson TEXT NOT NULL, valueType TEXT NOT NULL, source TEXT NOT NULL, updatedAt INTEGER NOT NULL, FOREIGN KEY(worldId) REFERENCES worlds(id) ON DELETE CASCADE)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_world_states_worldId_scope_stateKey ON world_states(worldId, scope, stateKey)")
                db.execSQL("CREATE TABLE IF NOT EXISTS world_state_history (id TEXT PRIMARY KEY NOT NULL, stateId TEXT NOT NULL, oldJson TEXT, newJson TEXT NOT NULL, source TEXT NOT NULL, sourceMessageId TEXT, createdAt INTEGER NOT NULL, FOREIGN KEY(stateId) REFERENCES world_states(id) ON DELETE CASCADE)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_world_state_history_stateId ON world_state_history(stateId)")
                db.execSQL("CREATE TABLE IF NOT EXISTS memories (id TEXT PRIMARY KEY NOT NULL, scope TEXT NOT NULL, ownerId TEXT, conversationId TEXT, worldId TEXT, factClass TEXT NOT NULL, content TEXT NOT NULL, weight REAL NOT NULL, pinned INTEGER NOT NULL, source TEXT NOT NULL, subject TEXT, predicate TEXT, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, expiresAt INTEGER)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_memories_ownerId ON memories(ownerId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_memories_conversationId ON memories(conversationId)")
                db.execSQL("CREATE TABLE IF NOT EXISTS memory_events (id TEXT PRIMARY KEY NOT NULL, memoryId TEXT NOT NULL, action TEXT NOT NULL, beforeJson TEXT, afterJson TEXT, source TEXT NOT NULL, createdAt INTEGER NOT NULL, FOREIGN KEY(memoryId) REFERENCES memories(id) ON DELETE CASCADE)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_memory_events_memoryId ON memory_events(memoryId)")
                db.execSQL("CREATE TABLE IF NOT EXISTS relationships (id TEXT PRIMARY KEY NOT NULL, worldId TEXT, conversationId TEXT, fromId TEXT NOT NULL, toId TEXT NOT NULL, relType TEXT NOT NULL, dimsJson TEXT NOT NULL, stage TEXT NOT NULL, updatedAt INTEGER NOT NULL)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_relationships_worldId_conversationId_fromId_toId ON relationships(worldId, conversationId, fromId, toId)")
                db.execSQL("CREATE TABLE IF NOT EXISTS relationship_history (id TEXT PRIMARY KEY NOT NULL, relationshipId TEXT NOT NULL, dim TEXT NOT NULL, oldValue TEXT, newValue TEXT NOT NULL, evidence TEXT, sourceMessageId TEXT, createdAt INTEGER NOT NULL, FOREIGN KEY(relationshipId) REFERENCES relationships(id) ON DELETE CASCADE)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_relationship_history_relationshipId ON relationship_history(relationshipId)")
                db.execSQL("CREATE TABLE IF NOT EXISTS scenes (id TEXT PRIMARY KEY NOT NULL, worldId TEXT, conversationId TEXT, name TEXT NOT NULL, content TEXT NOT NULL, timeRef TEXT, status TEXT NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE IF NOT EXISTS events (id TEXT PRIMARY KEY NOT NULL, worldId TEXT, conversationId TEXT, title TEXT NOT NULL, content TEXT NOT NULL, timeRef TEXT, status TEXT NOT NULL, participantsJson TEXT NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE IF NOT EXISTS agents (id TEXT PRIMARY KEY NOT NULL, name TEXT NOT NULL, characterId TEXT, role TEXT NOT NULL, prompt TEXT NOT NULL, modelConfigId TEXT, memoryScopeJson TEXT NOT NULL, visibilityJson TEXT NOT NULL, toolIdsJson TEXT NOT NULL, behaviorRulesJson TEXT NOT NULL, genParamsJson TEXT NOT NULL, schedulingJson TEXT, createdAt INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE IF NOT EXISTS prompt_presets (id TEXT PRIMARY KEY NOT NULL, name TEXT NOT NULL, parentPresetId TEXT, version INTEGER NOT NULL, modulesJson TEXT NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE IF NOT EXISTS knowledge_files (id TEXT PRIMARY KEY NOT NULL, name TEXT NOT NULL, content TEXT NOT NULL, enabled INTEGER NOT NULL, createdAt INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE IF NOT EXISTS prompt_builds (id TEXT PRIMARY KEY NOT NULL, conversationId TEXT, agentId TEXT, builtAt INTEGER NOT NULL, totalTokens INTEGER NOT NULL, budgetTokens INTEGER NOT NULL, modulesJson TEXT NOT NULL, truncationsJson TEXT NOT NULL, finalMessagesJson TEXT NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_prompt_builds_conversationId ON prompt_builds(conversationId)")
            }
        }

        /** v8→v9：会话参与者/编排策略/Preset 绑定。 */
        val MIGRATE_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE conversations ADD COLUMN `characterIdsJson` TEXT NOT NULL DEFAULT '[]'")
                db.execSQL("ALTER TABLE conversations ADD COLUMN `orchestratorPolicy` TEXT NOT NULL DEFAULT 'fixed'")
                db.execSQL("ALTER TABLE conversations ADD COLUMN promptPresetId TEXT")
            }
        }

        /** v11→v12：T-LOCK 消息锁定（增量，无损）。 */
        /** v12→v13：W2 Agent Runtime 数据层（A-3 batch-1：agent_runs/run_steps 新表 + tool_runs 加列；纯增量，v12 数据零风险）。 */
        val MIGRATE_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS agent_runs (
                        id TEXT PRIMARY KEY NOT NULL,
                        conversationId TEXT,
                        agentId TEXT,
                        status TEXT NOT NULL,
                        inputJson TEXT NOT NULL,
                        resultJson TEXT,
                        error TEXT,
                        loopCount INTEGER NOT NULL,
                        maxLoops INTEGER NOT NULL,
                        createdAt INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL,
                        finishedAt INTEGER
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_agent_runs_conversationId ON agent_runs (conversationId)")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS run_steps (
                        id TEXT PRIMARY KEY NOT NULL,
                        runId TEXT NOT NULL,
                        kind TEXT NOT NULL,
                        status TEXT NOT NULL,
                        inputJson TEXT NOT NULL,
                        outputJson TEXT,
                        error TEXT,
                        startedAt INTEGER,
                        finishedAt INTEGER,
                        createdAt INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_run_steps_runId ON run_steps (runId)")
                db.execSQL("ALTER TABLE tool_runs ADD COLUMN runId TEXT")
                db.execSQL("ALTER TABLE tool_runs ADD COLUMN stepId TEXT")
            }
        }

        // N-3b-1 v14：引用/绑定登记双表（specs/04 §3.1/3.2，纯增量——v13 既有数据零风险，同 v13 模式）。
        val MIGRATE_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS citations (
                        id TEXT PRIMARY KEY NOT NULL,
                        conversationId TEXT,
                        runId TEXT,
                        stepId TEXT,
                        kind TEXT NOT NULL,
                        name TEXT NOT NULL,
                        uri TEXT,
                        mimeType TEXT,
                        sizeBytes INTEGER,
                        metadataJson TEXT,
                        createdAt INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_citations_conversationId ON citations (conversationId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_citations_runId ON citations (runId)")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS bindings (
                        id TEXT PRIMARY KEY NOT NULL,
                        conversationId TEXT,
                        runId TEXT,
                        stepId TEXT,
                        refName TEXT NOT NULL,
                        toolKind TEXT NOT NULL,
                        payloadJson TEXT NOT NULL,
                        createdAt INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_bindings_refName ON bindings (refName)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_bindings_runId ON bindings (runId)")
            }
        }

        val MIGRATE_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE branch_messages ADD COLUMN `locked` INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** v10→v11：T-GREET 角色开场白（增量，无损）。 */
        val MIGRATE_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE characters ADD COLUMN greeting TEXT")
            }
        }

        /** v9→v10：T-CONFARCH 设置体系与工具生态（全部增量，无损）。 */
        val MIGRATE_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // 对话级扩展设置。
                db.execSQL("ALTER TABLE conversations ADD COLUMN `settingsJson` TEXT NOT NULL DEFAULT '{}'")
                // 生成预设（prompt_presets 复用加列）。
                db.execSQL("ALTER TABLE prompt_presets ADD COLUMN `presetKind` TEXT NOT NULL DEFAULT 'prompt'")
                db.execSQL("ALTER TABLE prompt_presets ADD COLUMN `paramsJson` TEXT NOT NULL DEFAULT '{}'")
                db.execSQL("ALTER TABLE prompt_presets ADD COLUMN modelConfigId TEXT")
                // 工具服务配置。
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS tool_services (
                        id TEXT PRIMARY KEY NOT NULL,
                        kind TEXT NOT NULL,
                        name TEXT NOT NULL,
                        baseUrl TEXT NOT NULL,
                        apiKeyEnc TEXT,
                        authMode TEXT NOT NULL,
                        requestTemplateJson TEXT NOT NULL,
                        responseParseJson TEXT NOT NULL,
                        maxResults INTEGER NOT NULL,
                        timeoutMs INTEGER NOT NULL,
                        enabled INTEGER NOT NULL,
                        sortOrder INTEGER NOT NULL,
                        createdAt INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_tool_services_kind ON tool_services(kind)")
                // 工具调用审计。
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS tool_runs (
                        id TEXT PRIMARY KEY NOT NULL,
                        conversationId TEXT,
                        messageId TEXT,
                        serviceId TEXT,
                        kind TEXT NOT NULL,
                        toolName TEXT NOT NULL,
                        argsJson TEXT NOT NULL,
                        status TEXT NOT NULL,
                        resultJson TEXT,
                        error TEXT,
                        durationMs INTEGER NOT NULL,
                        createdAt INTEGER NOT NULL,
                        finishedAt INTEGER
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_tool_runs_conversationId ON tool_runs(conversationId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_tool_runs_createdAt ON tool_runs(createdAt)")
                // 应用默认值（单行）。
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS app_defaults (
                        id TEXT PRIMARY KEY NOT NULL,
                        generationParamsJson TEXT NOT NULL,
                        defaultSearchServiceId TEXT,
                        toolPolicyJson TEXT NOT NULL,
                        updatedAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        /** v5→v6：生成统计增加错误分类与错误信息（null=成功行）。 */
        val MIGRATE_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE generation_stats ADD COLUMN errorCategory TEXT")
                db.execSQL("ALTER TABLE generation_stats ADD COLUMN errorMessage TEXT")
            }
        }

        /** v3→v4：会话思考档位 + 每轮生成统计表。 */
        val MIGRATE_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE conversations ADD COLUMN reasoningLevel TEXT")
                db.execSQL(
                    """
                    CREATE TABLE generation_stats (
                        id TEXT PRIMARY KEY NOT NULL,
                        conversationId TEXT,
                        messageId TEXT,
                        providerId TEXT NOT NULL,
                        providerName TEXT NOT NULL,
                        vendor TEXT NOT NULL,
                        model TEXT NOT NULL,
                        modelConfigId TEXT,
                        reasoningLevel TEXT NOT NULL,
                        promptTokens INTEGER,
                        completionTokens INTEGER,
                        reasoningTokens INTEGER,
                        totalTokens INTEGER,
                        durationMs INTEGER NOT NULL,
                        firstTokenMs INTEGER,
                        tokensPerSec REAL,
                        createdAt INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX index_generation_stats_conversationId ON generation_stats(conversationId)")
                db.execSQL("CREATE INDEX index_generation_stats_createdAt ON generation_stats(createdAt)")
            }
        }
    }
}
