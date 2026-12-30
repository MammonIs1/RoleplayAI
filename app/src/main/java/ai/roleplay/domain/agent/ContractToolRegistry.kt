package ai.roleplay.domain.agent

import ai.roleplay.domain.runtime.ToolCallRequest
import ai.roleplay.domain.runtime.ToolDefinition
import ai.roleplay.domain.runtime.ToolResult
import org.json.JSONArray

/**
 * AR-27a 工具契约（specs/07 §3.1，D-AR27-1；GPT-6.3 Astra 03①「契约先行」）。
 *
 * 规则：Agent 暴露的工具集 = toolIdsJson 声明集 ∩ registry 可用。
 * - definitions() 按声明集过滤（超声明工具不暴露——原实现裸 registry 全量暴露 web_search+web_fetch+image_search）；
 * - execute() 非声明工具拒绝（防御纵深：即使模型幻觉调用未声明工具也不执行）。
 *
 * 诚实边界：声明了但 delegate 不可用的工具=不暴露（definitions 过滤天然保证）；
 * 解析失败=空集=不暴露任何工具（不假装）。
 */
class ContractToolRegistry(
    private val delegate: ToolRegistry,
    private val declared: Set<String>,
) : ToolRegistry {

    override fun definitions(): List<ToolDefinition> =
        delegate.definitions().filter { it.name in declared }

    override suspend fun execute(request: ToolCallRequest): ToolResult {
        if (request.name !in declared) {
            return ToolResult(request.id, "工具未在 Agent 契约中声明：${request.name}", isError = true)
        }
        return delegate.execute(request)
    }

    companion object {
        /** Agent.toolIdsJson → 声明集（诚实：解析失败/null=空集=不暴露工具）。 */
        fun declaredFrom(toolIdsJson: String?): Set<String> = runCatching {
            val arr = JSONArray(toolIdsJson ?: "[]")
            (0 until arr.length()).map { arr.getString(it) }.toSet()
        }.getOrDefault(emptySet())
    }
}