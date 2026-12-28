package ai.roleplay.domain.tools

/**
 * 搜索提供方层级——「所有搜索方式都暴露给 AI」的落地基石。
 *
 * 每种搜索方式注册为一个 [SearchProvider]；[ai.roleplay.domain.agent.SearchToolRegistry]
 * 按优先级路由 + 失败降级 + 来源透明回报（工具状态行/结果头标注实际使用的提供方）。
 *
 * 分层（用户 2026-12-28 裁决）：API（主路径，可选）→ BUILTIN（内置兜底，免配置）→ CODE（代码执行器 agentic，后续阶段）。
 * 纯 JVM（零 Android 依赖），HTTP 注入可测。
 */
enum class SearchProviderKind {
    /** API 搜索：用户配置的搜索服务（Tavily/DeepSeek/自定义 SearXNG 端点等），模板驱动，需配置。 */
    API,

    /** 内置兜底搜索：Kotlin 原生多引擎聚合，免配置、尽力而为（best-effort）。 */
    BUILTIN,

    /** 代码执行器 agentic 搜索：AI 写代码搜索/抓取/解析（代码执行器阶段交付）。 */
    CODE,
}

/**
 * 统一搜索提供方接口。
 *
 * 实现约定：
 * - [available]=false 的提供方被路由器跳过（如 API 服务未配置）。
 * - [search] 返回 [SearchOutcome.Success]（可空结果列表=无命中，非失败）或 [SearchOutcome.Failure]。
 * - CancellationException 必须透传（取消不是搜索失败——结构化并发纪律，与 SearchToolRegistry 一致）。
 */
interface SearchProvider {
    /** 稳定标识（日志/状态行/设置引用）。 */
    val id: String

    /** 层级。 */
    val kind: SearchProviderKind

    /** 显示名（工具状态行 / 降级来源透明）。 */
    val label: String

    /** 当前是否可用（API：服务已配置且启用；BUILTIN：恒 true）。 */
    val available: Boolean

    /** 执行搜索；maxResults 为结果数上限（提供方按需截断）。 */
    suspend fun search(query: String, maxResults: Int): SearchOutcome
}
