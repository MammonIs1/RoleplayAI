package ai.roleplay.data.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** 模型供应商。api_key_enc 为 Keystore AES-GCM 密文，绝不存明文。 */
@Entity(tableName = "providers")
data class ProviderEntity(
    @PrimaryKey val id: String,
    val name: String,
    val baseUrl: String,
    val protocol: String,               // openai_compat|gemini|anthropic|custom
    val apiKeyEnc: String?,
    val defaultModel: String?,
    val timeoutMs: Long = 60000,
    val maxRetries: Int = 2,
    val concurrency: Int = 4,
    val headersJson: String = "{}",
    val extraParamsJson: String = "{}",
    val enabled: Boolean = true,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
)

/** 模型配置：供应商+模型名+生成参数+能力（可手动修正）+备用。 */
@Entity(
    tableName = "model_configs",
    foreignKeys = [
        ForeignKey(
            entity = ProviderEntity::class,
            parentColumns = ["id"],
            childColumns = ["providerId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("providerId")],
)
data class ModelConfigEntity(
    @PrimaryKey val id: String,
    val name: String,
    val providerId: String,
    val model: String,
    val paramsJson: String = "{}",
    val capabilitiesJson: String = "{}",
    val fallbackConfigId: String?,
    /** 0=自动（按厂商分组排序）；>0=用户拖动后的自定义顺序。 */
    @androidx.room.ColumnInfo(defaultValue = "0")
    val sortOrder: Int = 0,
    val createdAt: Long = 0,
)