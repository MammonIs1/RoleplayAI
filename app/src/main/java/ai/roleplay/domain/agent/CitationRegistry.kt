package ai.roleplay.domain.agent

import ai.roleplay.data.db.dao.RegistryDao
import ai.roleplay.data.db.entity.BindingEntity
import ai.roleplay.data.db.entity.CitationEntity
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * N-3b-1 · 引用/绑定登记 use case（specs/04 §3.1/3.2）——登记钩子 + lookup 校验。
 *
 * 设计要点：
 * - 登记钩子（工具结果落库点消费）：resourcesJson=JSON 数组 [{kind?,name,uri?,mimeType?,...meta}]
 *   → citation 逐资源（id={kind短名}-{runId8}-{stepId8}-{i}，可派生、会话内不碰撞）
 *   + binding 每工具调用一条（refName=turn{round}{tool短名}0，N-4 路径引用入口，payload=全量 resourcesJson）。
 * - 容错纪律（ToolRunRecorder 同范式）：逐项 runCatching——登记失败绝不影响主流程（工具结果照常回填）。
 * - lookup 校验语义（PART 12「不得编造引用 ID」）：存在=有效态；缺失=null（渲染侧诚实错误态）。
 * - 依赖倒置：DAO 注入（[FakeRegistryDao] 测试）；clock/idGen 可注入（AgentRunUseCase 同范式）。
 */
class CitationRegistry(
    private val dao: RegistryDao,
    private val clock: () -> Long = System::currentTimeMillis,
) {

    data class RegisterCounts(val citations: Int = 0, val bindings: Int = 0)

    companion object {
        /**
         * citation id 派生（单一来源——register 与 SearchToolRegistry 的 ref 内嵌共用，防漂移）：
         * {kind短名}-{runId前8}-{stepId前8}-{i}；runId/stepId 缺失 → null（手动注入等场景不内嵌 ref）。
         */
        fun deriveCitationId(kind: String, runId: String?, stepId: String?, i: Int): String? {
            if (runId.isNullOrBlank() || stepId.isNullOrBlank()) return null
            return "${kind.take(6)}-${runId.take(8)}-${stepId.take(8)}-$i"
        }
    }

    /**
     * 登记钩子：工具结果结构化资源 → citations + bindings。
     * @param round 工具调用轮次序号（binding refName=turn{round}{tool}0 的 N）
     * @return 成功登记计数（解析失败/空资源 = 0/0，不抛）
     */
    fun register(
        conversationId: String?,
        runId: String,
        stepId: String,
        toolName: String,
        round: Int,
        resourcesJson: String?,
    ): RegisterCounts {
        if (resourcesJson.isNullOrBlank()) return RegisterCounts()
        val arr = runCatching { JSONArray(resourcesJson) }.getOrNull() ?: return RegisterCounts()
        val now = clock()
        var citationCount = 0
        for (i in 0 until arr.length()) {
            val item = runCatching { arr.optJSONObject(i) }.getOrNull() ?: continue
            val name = item.optString("name")
            if (name.isBlank()) continue // 无名资源跳过（不虚构 name；循环体 continue 非 lambda 内）
            val kind = item.optString("kind").ifBlank { "url" }.lowercase()
            val id = deriveCitationId(kind, runId, stepId, i) ?: "$kind-$i" // runId/stepId 缺失兜底（登记仍成立，可派生性降级）
            val meta = JSONObject().apply {
                item.keys().forEach { k -> if (k != "kind" && k != "name") put(k, item.opt(k)) }
            }
            runCatching {
                dao.upsertCitation(
                    CitationEntity(
                        id = id,
                        conversationId = conversationId,
                        runId = runId,
                        stepId = stepId,
                        kind = kind,
                        name = name,
                        uri = item.optString("uri").ifBlank { null },
                        mimeType = item.optString("mimeType").ifBlank { null },
                        sizeBytes = if (item.has("sizeBytes")) item.optLong("sizeBytes") else null,
                        metadataJson = if (meta.length() > 0) meta.toString() else null,
                        createdAt = now,
                    ),
                )
                citationCount++
            }
        }
        // binding：每工具调用一条（payload=全量资源；refName=turn{round}{tool短名}0——N-4 路径入口）
        val toolShort = toolName.replace(Regex("[^a-zA-Z0-9]"), "").lowercase().take(12).ifBlank { "tool" }
        val refName = "turn${round}${toolShort}0"
        val bindingCount = runCatching {
            dao.upsertBinding(
                BindingEntity(
                    id = "b-$refName-$stepId",
                    conversationId = conversationId,
                    runId = runId,
                    stepId = stepId,
                    refName = refName,
                    toolKind = toolShort,
                    payloadJson = resourcesJson,
                    createdAt = now,
                ),
            )
            1
        }.getOrDefault(0)
        return RegisterCounts(citationCount, bindingCount)
    }

    /** 引用 lookup（PART 12 校验源）：存在=有效；缺失=null（渲染侧诚实错误态）。 */
    fun lookupCitation(id: String): CitationEntity? = runCatching { dao.getCitation(id) }.getOrNull()

    /** 绑定 lookup（N-4 声明表查询入口）：refName 存在性=「已声明引用」。
     * AR-6 修复：会话作用域——refName=turn{round}{tool}0 跨 run 同构再生，无作用域查询=跨会话误绑定（N-4-4 前置）。 */
    fun lookupBinding(refName: String, conversationId: String?): BindingEntity? =
        runCatching { dao.getBinding(refName, conversationId) }.getOrNull()
}
