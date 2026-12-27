package ai.roleplay.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import ai.roleplay.data.db.entity.GenerationStatsEntity

@Dao
interface StatsDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insert(entity: GenerationStatsEntity)

    @Query("SELECT * FROM generation_stats ORDER BY createdAt DESC")
    fun all(): List<GenerationStatsEntity>

    @Query("SELECT * FROM generation_stats WHERE conversationId = :cid ORDER BY createdAt DESC")
    fun forConversation(cid: String): List<GenerationStatsEntity>

    @Query("SELECT * FROM generation_stats WHERE conversationId = :cid ORDER BY createdAt DESC LIMIT 1")
    fun latestOf(cid: String): GenerationStatsEntity?

    @Query("SELECT COUNT(*) FROM generation_stats")
    fun count(): Int

    // P2-12：会话删除时级联清理统计。
    @Query("DELETE FROM generation_stats WHERE conversationId = :cid")
    fun deleteOf(cid: String)
}
