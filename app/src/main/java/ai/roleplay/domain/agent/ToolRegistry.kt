package ai.roleplay.domain.agent

import ai.roleplay.data.db.entity.ToolServiceEntity
import ai.roleplay.domain.runtime.ToolCallRequest
import ai.roleplay.domain.runtime.ToolDefinition
import ai.roleplay.domain.runtime.ToolResult
import ai.roleplay.domain.tools.SearchOutcome
import kotlinx.coroutines.CancellationException
import ai.roleplay.domain.tools.SearchResult
import org.json.JSONObject

/**
 * W2 工具注册表——Agent 可用工具的定义与执行（工具循环消费端）。
 *
 * 依赖倒置：外部能力全部函数注入（fake 可测；生产由容器组装：服务查询/密钥解密/SearchExecutor）。
 * execute 为 suspend（真实 IO 工具）；简单同步工具可继续走 [ToolExecutor]（编排器 elvis 链 registry 优先）。
 */
interface ToolRegistry {
    /** 全部工具定义（→ 请求 tools 参数）。 */
    fun definitions(): List<ToolDefinition>

    /** 执行（runId/stepId 关联由编排器写入 request）。 */
    suspend fun execute(request: ToolCallRequest): ToolResult
}

/**
 * 首个真实工具：**web_search**——复用 SearchExecutor（W0-07 SSRF 防护/2MB 上限/超时/重定向逐跳复验全在位）。
 *
 * v1 语义：单工具定义；执行取第一个可用搜索服务（多服务选择/多工具类型随扩展轮）。
 * 结果截断 8000 字符防上下文膨胀；失败一律 isError=true（编排器注入 tool 消息，模型可见可换路径）。
 */
class SearchToolRegistry(
    private val serviceProvider: () -> ToolServiceEntity?,
    private val apiKeyProvider: (ToolServiceEntity) -> String?,
    private val searchRunner: suspend (ToolServiceEntity, String?, String) -> SearchOutcome,
) : ToolRegistry {

    override fun definitions(): List<ToolDefinition> = listOf(
        ToolDefinition(
            name = "web_search",
            description = "联网搜索，返回结果摘要（标题/链接/片段）。用于时效信息、事实核查。参数：{\"query\": \"搜索词\"}",
            parametersJson = """{"type":"object","properties":{"query":{"type":"string","description":"搜索词"}},"required":["query"]}""",
        )
    )

    companion object {
        /**
         * W2：搜索服务解析（纯函数可测）——默认服务（defaultSearchServiceId）优先；
         * 未配置/已停用/不存在时回落第一个启用服务。
         */
        fun resolveService(services: List<ToolServiceEntity>, preferredId: String?): ToolServiceEntity? {
            val enabled = services.filter { it.enabled }
            return preferredId?.let { pid -> enabled.firstOrNull { it.id == pid } } ?: enabled.firstOrNull()
        }
    }

    override suspend fun execute(request: ToolCallRequest): ToolResult {
        val query = runCatching { JSONObject(request.argumentsJson).optString("query", "").trim() }
            .getOrDefault("")
        if (query.isEmpty()) return ToolResult(request.id, "缺少 query 参数", isError = true)
        val service = serviceProvider()
            ?: return ToolResult(request.id, "未配置搜索服务（设置 → 工具服务）", isError = true)
        // W2 健壮性：CancellationException 必须透传（取消不是工具失败——结构化并发纪律；
        // runCatching 吞 CE 会让「停止」多烧一轮模型调用才生效）
        val outcome = try {
            searchRunner(service, apiKeyProvider(service), query)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            return ToolResult(request.id, "搜索执行异常：${(e.message ?: e.javaClass.simpleName).take(200)}", isError = true)
        }
        return when (outcome) {
            is SearchOutcome.Success -> {
                val formatted = if (outcome.results.isEmpty()) {
                    "未找到相关结果。"
                } else {
                    val body = outcome.results.joinToString("\n") { "• ${it.title}\n  ${it.url}\n  ${it.snippet}" }
                    "搜索结果（${outcome.results.size} 条）：\n$body"
                }
                ToolResult(request.id, formatted.take(8000))
            }
            is SearchOutcome.Failure -> ToolResult(request.id, "搜索失败：${outcome.message.take(300)}", isError = true)
        }
    }
}