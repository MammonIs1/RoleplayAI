package ai.roleplay.data.db.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * N-3b-1 · 引用登记实体（specs/04 §3.1）——ref/citation_id 指向此处；
 * PART 12「不得编造引用 ID」校验源（lookup 存在=有效，缺失=诚实错误态）。
 * 索引名与 MIGRATE_13_14 DDL 一致（KSP schema 校验锚定）。
 */
@Entity(
    tableName = "citations",
    indices = [Index("conversationId"), Index("runId")],
)
data class CitationEntity(
    /** {kind短名}-{runId前8}-{stepId前8}-{资源序号}（可派生、会话内不碰撞；同步骤多资源以序号区分）。 */
    @PrimaryKey val id: String,
    val conversationId: String? = null,
    val runId: String? = null,
    val stepId: String? = null,
    /** file | image | doc | url | artifact（缺省 url）。 */
    val kind: String = "url",
    val name: String,
    val uri: String? = null,
    val mimeType: String? = null,
    val sizeBytes: Long? = null,
    /** 扩展（snippet/来源服务等；黑盒透传原则，specs/04 §3.1）。 */
    val metadataJson: String? = null,
    val createdAt: Long = 0,
)

/**
 * N-3b-1 · 绑定登记实体（specs/04 §3.2，PART 11 登记侧）——
 * N-4 求值侧消费的「声明表」（11.1「只使用已声明的数据引用」= 本表 refName 存在性）。
 */
@Entity(
    tableName = "bindings",
    indices = [Index("refName"), Index("runId")],
)
data class BindingEntity(
    @PrimaryKey val id: String,
    val conversationId: String? = null,
    val runId: String? = null,
    val stepId: String? = null,
    /** turn{N}{tool短名}{idx}（N=工具调用轮次，A3 §5.1 派生规则；N-4 路径引用入口）。 */
    val refName: String,
    val toolKind: String,
    /** 结构化工具结果载荷（黑盒透传；N-4 路径解析器 reference.field/array[0] 消费）。 */
    val payloadJson: String,
    val createdAt: Long = 0,
)