package ai.roleplay.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import ai.roleplay.data.db.entity.*

@Dao
interface CharacterDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE) fun upsert(e: CharacterEntity)
    // CASCADE 安全：编辑已有角色必须走 UPDATE——REPLACE=先 DELETE 再 INSERT，
    // 会触发 character_fields 的 onDelete=CASCADE 级联删除（静默丢字段）。
    @Update fun update(e: CharacterEntity)
    @Insert(onConflict = OnConflictStrategy.REPLACE) fun upsertField(e: CharacterFieldEntity)
    @Query("SELECT * FROM characters ORDER BY updatedAt DESC") fun all(): List<CharacterEntity>
    @Query("SELECT * FROM characters WHERE id = :id") fun get(id: String): CharacterEntity?
    @Query("SELECT * FROM character_fields WHERE characterId = :cid ORDER BY sortOrder") fun fieldsOf(cid: String): List<CharacterFieldEntity>
    @Query("SELECT * FROM character_fields") fun allFields(): List<CharacterFieldEntity>
    @Query("DELETE FROM character_fields WHERE id = :id") fun deleteField(id: String)
    @Query("DELETE FROM characters WHERE id = :id") fun delete(id: String)
}

@Dao
interface WorldDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE) fun upsertWorld(e: WorldEntity)
    @Update fun updateWorld(e: WorldEntity) // CASCADE 安全：编辑世界勿用 REPLACE（会级联删 worldbook_entries/world_states）
    @Insert(onConflict = OnConflictStrategy.REPLACE) fun upsertEntry(e: WorldbookEntryEntity)
    @Insert(onConflict = OnConflictStrategy.REPLACE) fun upsertState(e: WorldStateEntity)
    @Update fun updateState(e: WorldStateEntity) // CASCADE 安全：编辑状态勿用 REPLACE（会级联删 world_state_history）
    @Insert(onConflict = OnConflictStrategy.REPLACE) fun insertStateHistory(e: WorldStateHistoryEntity)
    @Insert(onConflict = OnConflictStrategy.REPLACE) fun upsertScene(e: SceneEntity)
    @Insert(onConflict = OnConflictStrategy.REPLACE) fun upsertEvent(e: EventEntity)
    @Query("SELECT * FROM worlds ORDER BY updatedAt DESC") fun allWorlds(): List<WorldEntity>
    @Query("SELECT * FROM worlds WHERE id = :id") fun getWorld(id: String): WorldEntity?
    @Query("SELECT * FROM worldbook_entries WHERE worldId = :wid AND enabled = 1 ORDER BY priority DESC, sortOrder")
    fun enabledEntries(wid: String): List<WorldbookEntryEntity>
    @Query("SELECT * FROM worldbook_entries WHERE worldId = :wid ORDER BY priority DESC, sortOrder")
    fun allEntries(wid: String): List<WorldbookEntryEntity>
    @Query("SELECT * FROM worldbook_entries") fun allEntriesAll(): List<WorldbookEntryEntity>
    @Query("SELECT * FROM worldbook_entries WHERE id = :id") fun getEntry(id: String): WorldbookEntryEntity?
    @Query("SELECT * FROM world_states WHERE worldId = :wid") fun statesOf(wid: String): List<WorldStateEntity>
    @Query("SELECT * FROM world_states") fun allStates(): List<WorldStateEntity>
    @Query("SELECT * FROM world_state_history WHERE stateId = :sid ORDER BY createdAt DESC") fun historyOf(sid: String): List<WorldStateHistoryEntity>
    @Query("SELECT * FROM world_state_history") fun allStateHistory(): List<WorldStateHistoryEntity>
    @Query("SELECT * FROM scenes WHERE conversationId = :cid OR worldId = :wid ORDER BY updatedAt DESC")
    fun scenesOf(wid: String?, cid: String?): List<SceneEntity>
    @Query("SELECT * FROM scenes") fun allScenes(): List<SceneEntity>
    @Query("SELECT * FROM events WHERE conversationId = :cid OR worldId = :wid ORDER BY updatedAt DESC")
    fun eventsOf(wid: String?, cid: String?): List<EventEntity>
    @Query("SELECT * FROM events") fun allEvents(): List<EventEntity>
    @Query("DELETE FROM worldbook_entries WHERE id = :id") fun deleteEntry(id: String)
    @Query("DELETE FROM worlds WHERE id = :id") fun deleteWorld(id: String)
    @Query("DELETE FROM world_states WHERE id = :id") fun deleteState(id: String)
    @Query("DELETE FROM scenes WHERE id = :id") fun deleteScene(id: String)
    @Query("DELETE FROM events WHERE id = :id") fun deleteEvent(id: String)
}

@Dao
interface MemoryDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE) fun upsert(e: MemoryEntity)
    @Update fun update(e: MemoryEntity) // CASCADE 安全：编辑记忆勿用 REPLACE（会级联删 memory_events）
    @Insert(onConflict = OnConflictStrategy.REPLACE) fun insertEvent(e: MemoryEventEntity)
    @Query("SELECT * FROM memories ORDER BY pinned DESC, weight DESC, updatedAt DESC") fun all(): List<MemoryEntity>
    @Query("SELECT * FROM memories WHERE conversationId = :cid OR conversationId IS NULL ORDER BY pinned DESC, weight DESC")
    fun forConversation(cid: String): List<MemoryEntity>
    @Query("SELECT * FROM memories WHERE ownerId = :owner ORDER BY pinned DESC, weight DESC") fun ofOwner(owner: String): List<MemoryEntity>
    @Query("SELECT * FROM memories WHERE content LIKE '%' || :q || '%' OR subject LIKE '%' || :q || '%' ORDER BY pinned DESC")
    fun search(q: String): List<MemoryEntity>
    @Query("SELECT * FROM memories WHERE id = :id") fun get(id: String): MemoryEntity?
    @Query("SELECT * FROM memory_events WHERE memoryId = :mid ORDER BY createdAt DESC") fun eventsOf(mid: String): List<MemoryEventEntity>
    @Query("SELECT * FROM memory_events") fun allEvents(): List<MemoryEventEntity>
    @Query("SELECT * FROM memories WHERE ownerId = :owner AND subject = :subject AND factClass != 'expired'")
    fun bySubject(owner: String, subject: String): List<MemoryEntity>
    @Query("DELETE FROM memories WHERE id = :id") fun delete(id: String)
}

@Dao
interface RelationshipDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE) fun upsert(e: RelationshipEntity)
    @Update fun update(e: RelationshipEntity) // CASCADE 安全：编辑关系勿用 REPLACE（会级联删 relationship_history）
    @Insert(onConflict = OnConflictStrategy.REPLACE) fun insertHistory(e: RelationshipHistoryEntity)
    @Query("SELECT * FROM relationships WHERE conversationId = :cid OR worldId = :wid") fun of(wid: String?, cid: String?): List<RelationshipEntity>
    @Query("SELECT * FROM relationships") fun allRelationships(): List<RelationshipEntity>
    @Query("SELECT * FROM relationship_history WHERE relationshipId = :rid ORDER BY createdAt DESC") fun history(rid: String): List<RelationshipHistoryEntity>
    @Query("SELECT * FROM relationship_history") fun allHistory(): List<RelationshipHistoryEntity>
    @Query("SELECT * FROM relationships WHERE id = :id") fun get(id: String): RelationshipEntity?
    @Query("DELETE FROM relationships WHERE id = :id") fun delete(id: String)
}

@Dao
interface AgentDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE) fun upsert(e: AgentEntity)
    @Query("SELECT * FROM agents ORDER BY createdAt") fun all(): List<AgentEntity>
    @Query("SELECT * FROM agents WHERE id = :id") fun get(id: String): AgentEntity?
    @Query("DELETE FROM agents WHERE id = :id") fun delete(id: String)
}

@Dao
interface PromptDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE) fun upsertPreset(e: PromptPresetEntity)
    @Query("SELECT * FROM prompt_presets ORDER BY updatedAt DESC") fun allPresets(): List<PromptPresetEntity>
    @Query("SELECT * FROM prompt_presets WHERE id = :id") fun getPreset(id: String): PromptPresetEntity?
    @Query("DELETE FROM prompt_presets WHERE id = :id") fun deletePreset(id: String)
    @Insert(onConflict = OnConflictStrategy.REPLACE) fun insertBuild(e: PromptBuildEntity)
    @Query("SELECT * FROM prompt_builds WHERE conversationId = :cid ORDER BY builtAt DESC LIMIT 1")
    fun latestBuild(cid: String): PromptBuildEntity?
    @Query("SELECT * FROM prompt_builds") fun allBuilds(): List<PromptBuildEntity>
    // E-08 修复（源码复核）：删除会话时级联清理 Prompt 构建记录（含完整请求正文，属敏感残留）
    @Query("DELETE FROM prompt_builds WHERE conversationId = :cid") fun deleteBuildsOf(cid: String)
}

@Dao
interface KnowledgeDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE) fun upsert(e: KnowledgeFileEntity)
    @Query("SELECT * FROM knowledge_files WHERE enabled = 1") fun allEnabled(): List<KnowledgeFileEntity>
    @Query("SELECT * FROM knowledge_files ORDER BY createdAt DESC") fun all(): List<KnowledgeFileEntity>
    @Query("DELETE FROM knowledge_files WHERE id = :id") fun delete(id: String)
}
