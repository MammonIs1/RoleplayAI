package ai.roleplay.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Update
import androidx.room.Query
import ai.roleplay.data.db.entity.ModelConfigEntity
import ai.roleplay.data.db.entity.ProviderEntity

@Dao
interface ProviderDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsertProvider(entity: ProviderEntity)
    // CASCADE 安全：编辑供应商勿用 REPLACE（会级联删 model_configs）
    @Update fun updateProvider(e: ai.roleplay.data.db.entity.ProviderEntity)

    @Query("SELECT * FROM providers WHERE id = :id")
    fun getProvider(id: String): ProviderEntity?

    @Query("SELECT * FROM providers ORDER BY createdAt")
    fun allProviders(): List<ProviderEntity>

    @Query("DELETE FROM providers WHERE id = :id")
    fun deleteProvider(id: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsertModelConfig(entity: ModelConfigEntity)

    @Query("SELECT * FROM model_configs WHERE id = :id")
    fun getModelConfig(id: String): ModelConfigEntity?

    @Query("SELECT * FROM model_configs WHERE providerId = :pid ORDER BY createdAt")
    fun modelConfigsOf(pid: String): List<ModelConfigEntity>

    @Query("SELECT * FROM model_configs ORDER BY createdAt")
    fun allModelConfigs(): List<ModelConfigEntity>

    @Query("DELETE FROM model_configs WHERE id = :id")
    fun deleteModelConfig(id: String)

    @Query("UPDATE model_configs SET sortOrder = :order WHERE id = :id")
    fun updateSortOrder(id: String, order: Int)
}