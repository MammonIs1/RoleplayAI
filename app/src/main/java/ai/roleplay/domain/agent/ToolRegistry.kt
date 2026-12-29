package ai.roleplay.domain.agent

import ai.roleplay.data.db.entity.ToolServiceEntity
import ai.roleplay.domain.runtime.ToolCallRequest
import ai.roleplay.domain.runtime.ToolDefinition
import ai.roleplay.domain.runtime.ToolResult
import ai.roleplay.domain.tools.ImageSearchOutcome
import ai.roleplay.domain.tools.ImageSearchProvider
import ai.roleplay.domain.tools.SearchOutcome
import ai.roleplay.domain.tools.SearchProvider
import ai.roleplay.domain.tools.SearchProviderKind
import ai.roleplay.domain.tools.WebFetchOutcome
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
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
 * API 层搜索提供方——包装用户配置的搜索服务（tool_services 表）+ SearchExecutor
 * （W0-07 SSRF 防护/2MB 上限/超时/重定向逐跳复验全在位）。
 *
 * 「主路径」：配置了搜索服务时 available=true；路由器将其排在 BUILTIN 之前。
 * 服务解析（[resolveService]）：默认服务优先，未配置/停用/不存在回落第一个启用服务。
 */
class ServiceSearchProvider(
    private val serviceProvider: () -> ToolServiceEntity?,
    private val apiKeyProvider: (ToolServiceEntity) -> String?,
    private val searchRunner: suspend (ToolServiceEntity, String?, String) -> SearchOutcome,
    private val baseLabel: String = "搜索服务",
) : SearchProvider {
    override val id = "api"
    override val kind = SearchProviderKind.API

    private val service: ToolServiceEntity? get() = runCatching { serviceProvider() }.getOrNull()
    override val label: String get() = service?.name?.takeIf { it.isNotBlank() } ?: baseLabel
    override val available: Boolean get() = service != null

    override suspend fun search(query: String, maxResults: Int): SearchOutcome {
        val svc = service ?: return SearchOutcome.Failure("未配置搜索服务")
        return searchRunner(svc, apiKeyProvider(svc), query)
    }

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
}

/**
 * W2 工具注册表（搜索架构统一版）——向模型暴露 **web_search**（多提供方路由）+ **web_fetch**（阅读器模式）。
 *
 * 「所有搜索方式都暴露给 AI」（用户 2026-12-28 裁决）的落地：
 * - web_search 按 [searchProviders] 优先级路由（API 主路径 → BUILTIN 兜底 → CODE 后续），
 *   失败**自动降级**到下一提供方；结果头标注实际来源（`· via 内置搜索（尽力而为）`），降级透明。
 * - web_fetch 阅读器模式抓取任意页面 → 干净正文（搜索找到链接后读详情；token 高效抗结构变化）。
 *
 * 健壮性纪律（沿用 W2）：CancellationException 透传（取消不是工具失败）；结果截断防上下文膨胀；
 * 失败一律 isError=true（编排器注入 tool 消息，模型可见可换路径）。
 */
class SearchToolRegistry(
    private val searchProviders: List<SearchProvider>,
    private val webFetcher: suspend (String) -> WebFetchOutcome,
    /** N-3b-3：图片搜索提供方（空=不声明 image_search 工具——诚实，不声明不可执行的工具）。 */
    private val imageProviders: List<ImageSearchProvider> = emptyList(),
) : ToolRegistry {

    override fun definitions(): List<ToolDefinition> = listOf(
        ToolDefinition(
            name = "web_search",
            description = "联网搜索，返回结果摘要（标题/链接/片段）。自动选用最佳可用搜索方式（已配置搜索服务优先，未配置时用内置搜索）。用于时效信息、事实核查。参数：{\"query\": \"搜索词\", \"maxResults\": 可选结果数上限}",
            parametersJson = """{"type":"object","properties":{"query":{"type":"string","description":"搜索词"},"maxResults":{"type":"integer","description":"结果数上限（默认5）"}},"required":["query"]}""",
        ),
        ToolDefinition(
            name = "web_fetch",
            description = "抓取任意网页并返回干净正文（阅读器模式，已剥离导航/脚本等噪声）。用于读取 web_search 找到的具体页面。参数：{\"url\": \"网页地址\"}",
            parametersJson = """{"type":"object","properties":{"url":{"type":"string","description":"网页地址"}},"required":["url"]}""",
        ),
    ) + if (imageProviders.isNotEmpty()) listOf(
        // N-3b-3：图片搜索（提供方存在才声明——工具可见性与可执行性一致）
        ToolDefinition(
            name = "image_search",
            description = "图片搜索，返回图片直链与源页面（可用于 async-image 引用或 markdown 图片）。用于找图、配图、视觉参考。参数：{\"query\": \"图片搜索词\", \"count\": 可选数量上限}",
            parametersJson = """{"type":"object","properties":{"query":{"type":"string","description":"图片搜索词"},"count":{"type":"integer","description":"数量上限（默认5）"}},"required":["query"]}""",
        ),
    ) else emptyList()

    override suspend fun execute(request: ToolCallRequest): ToolResult = when (request.name) {
        "web_search" -> runSearch(request)
        "web_fetch" -> runFetch(request)
        "image_search" -> runImageSearch(request)
        else -> ToolResult(request.id, "未知工具：${request.name}", isError = true)
    }

    private suspend fun runSearch(request: ToolCallRequest): ToolResult {
        val args = runCatching { JSONObject(request.argumentsJson) }.getOrNull() ?: JSONObject()
        val query = args.optString("query", "").trim()
        if (query.isEmpty()) return ToolResult(request.id, "缺少 query 参数", isError = true)
        val maxResults = args.optInt("maxResults", 5).coerceIn(1, 20)
        val available = searchProviders.filter { it.available }
        if (available.isEmpty()) {
            return ToolResult(request.id, "无可用搜索方式（未配置搜索服务且内置搜索不可用）", isError = true)
        }
        val failures = mutableListOf<String>()
        for (provider in available) {
            val outcome = try {
                provider.search(query, maxResults)
            } catch (ce: CancellationException) {
                throw ce // 取消透传纪律（取消不是搜索失败）
            } catch (e: Exception) {
                failures += "${provider.label}：${(e.message ?: e.javaClass.simpleName).take(120)}"
                continue // 降级到下一提供方
            }
            return when (outcome) {
                is SearchOutcome.Success -> {
                    val source = " · via ${provider.label}"
                    val formatted = if (outcome.results.isEmpty()) {
                        "未找到相关结果$source。"
                    } else {
                        // N-3b-2：结果内嵌 [ref:{citationId}]（与 CitationRegistry.deriveCitationId 同源——
                        // 模型可见 ref → 可输出 <cite ref=…>/<filecite ref=…> → 渲染侧 lookup 校验闭环；
                        // runId/stepId 缺失（手动注入）→ 不内嵌（诚实，不虚构 ref）
                        val body = outcome.results.mapIndexed { i, r ->
                            val ref = CitationRegistry.deriveCitationId("url", request.runId, request.stepId, i)
                            "• ${r.title}\n  ${r.url}\n  ${r.snippet}" + (ref?.let { "\n  [ref:$it]" } ?: "")
                        }.joinToString("\n")
                        "搜索结果（${outcome.results.size} 条$source）：\n$body"
                    }
                    // N-3b-1：结构化资源登记载荷（格式化前的结构化结果 → resourcesJson；
                    // 编排器登记钩子消费 → citations(kind=url)+bindings，specs/04 §3.1）
                    val resourcesJson = if (outcome.results.isEmpty()) null else JSONArray().apply {
                        outcome.results.forEach { r ->
                            put(
                                JSONObject().apply {
                                    put("kind", "url")
                                    put("name", r.title)
                                    put("uri", r.url)
                                    put("snippet", r.snippet)
                                },
                            )
                        }
                    }.toString()
                    ToolResult(request.id, formatted.take(8000), resourcesJson = resourcesJson)
                }
                is SearchOutcome.Failure -> {
                    failures += "${provider.label}：${outcome.message.take(150)}"
                    continue // 降级到下一提供方
                }
            }
        }
        return ToolResult(
            request.id,
            "搜索失败（已尝试 ${available.size} 种方式）：${failures.joinToString("；").take(300)}",
            isError = true,
        )
    }

    /**
     * N-3b-3：image_search 执行——提供方路由（优先级序，失败降级下一方，同 runSearch 范式）；
     * 成功 → 模型可见格式化文本（内嵌 [ref:{citationId}]，与 CitationRegistry.deriveCitationId 同源）
     * + resourcesJson(kind=image)（编排器登记钩子 → citations+bindings，specs/04 §3.3）。
     * CE 透传纪律同 runSearch（取消不是搜索失败）。
     */
    private suspend fun runImageSearch(request: ToolCallRequest): ToolResult {
        val args = runCatching { JSONObject(request.argumentsJson) }.getOrNull() ?: JSONObject()
        val query = args.optString("query", "").trim()
        if (query.isEmpty()) return ToolResult(request.id, "缺少 query 参数", isError = true)
        val maxResults = args.optInt("count", args.optInt("maxResults", 5)).coerceIn(1, 20)
        val available = imageProviders.filter { it.available }
        if (available.isEmpty()) {
            return ToolResult(request.id, "无可用图片搜索方式（未配置图片服务且内置图片搜索不可用）", isError = true)
        }
        val failures = mutableListOf<String>()
        for (provider in available) {
            val outcome = try {
                provider.search(query, maxResults)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                failures += "${provider.label}：${(e.message ?: e.javaClass.simpleName).take(120)}"
                continue
            }
            return when (outcome) {
                is ImageSearchOutcome.Success -> {
                    val source = " · via ${provider.label}"
                    val formatted = if (outcome.results.isEmpty()) {
                        "未找到相关图片$source。"
                    } else {
                        val body = outcome.results.mapIndexed { i, r ->
                            val ref = CitationRegistry.deriveCitationId("image", request.runId, request.stepId, i)
                            "• ${r.title}\n  图片：${r.imageUrl}" +
                                (r.pageUrl?.let { "\n  源页：$it" } ?: "") +
                                (ref?.let { "\n  [ref:$it]" } ?: "")
                        }.joinToString("\n")
                        "图片搜索结果（${outcome.results.size} 张$source）：\n$body"
                    }
                    val resourcesJson = if (outcome.results.isEmpty()) null else JSONArray().apply {
                        outcome.results.forEach { r ->
                            put(
                                JSONObject().apply {
                                    put("kind", "image")
                                    put("name", r.title)
                                    put("uri", r.imageUrl)
                                    r.pageUrl?.let { put("pageUrl", it) }
                                    r.description?.let { put("desc", it) }
                                },
                            )
                        }
                    }.toString()
                    ToolResult(request.id, formatted.take(8000), resourcesJson = resourcesJson)
                }
                is ImageSearchOutcome.Failure -> {
                    failures += "${provider.label}：${outcome.message.take(150)}"
                    continue // 降级到下一提供方
                }
            }
        }
        return ToolResult(
            request.id,
            "图片搜索失败（已尝试 ${available.size} 种方式）：${failures.joinToString("；").take(300)}",
            isError = true,
        )
    }

    private suspend fun runFetch(request: ToolCallRequest): ToolResult {
        val args = runCatching { JSONObject(request.argumentsJson) }.getOrNull() ?: JSONObject()
        val url = args.optString("url", "").trim()
        if (url.isEmpty()) return ToolResult(request.id, "缺少 url 参数", isError = true)
        val outcome = try {
            webFetcher(url)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            return ToolResult(request.id, "抓取异常：${(e.message ?: e.javaClass.simpleName).take(200)}", isError = true)
        }
        return when (outcome) {
            is WebFetchOutcome.Success -> {
                val header = if (outcome.title.isNotEmpty()) "页面：${outcome.title}\n" else ""
                val body = if (outcome.text.isBlank()) "（页面正文为空或无法提取）" else outcome.text
                ToolResult(request.id, (header + body).take(12_000))
            }
            is WebFetchOutcome.Failure -> ToolResult(request.id, "抓取失败：${outcome.message.take(300)}", isError = true)
        }
    }
}