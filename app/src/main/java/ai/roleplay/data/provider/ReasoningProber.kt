package ai.roleplay.data.provider

import ai.roleplay.core.model.ModelVendor
import ai.roleplay.domain.provider.ChatMessage
import ai.roleplay.domain.provider.ChatRequest

/**
 * 思考档位实测探测（docs/providers.md §7 扩展）。
 *
 * 原理：对每个候选档位发送最小请求（max_tokens=1）。
 * - HTTP 400/404/422（参数校验类错误）→ 该档位不支持；
 * - 2xx → 支持；
 * - 401/403 → 认证问题，终止并标记；网络/5xx → 结果不可信，终止标记。
 *
 * 已知局限（UI 须知）：部分供应商会静默忽略未知参数（不报错），探测会误报「全部支持」。
 * 仅对 effort 型模型探测；toggle/always 型跳过。
 */
class ReasoningProber(
    private val client: okhttp3.OkHttpClient = OpenAiCompatProvider.defaultClient(),
) {

    data class Result(
        val model: String,
        val supported: List<String>,
        /** ok | auth_error | error | skipped */
        val status: String,
        val detail: String? = null,
    )

    fun probe(
        baseUrl: String,
        apiKey: String,
        model: String,
        isCancelled: () -> Boolean = { false },
    ): Result {
        val provider = OpenAiCompatProvider(baseUrl, apiKey, client)
        val supported = mutableListOf<String>()
        for (level in ModelVendor.REASONING_LEVELS) {
            if (isCancelled()) return Result(model, supported, "ok", "已停止")
            try {
                provider.generate(
                    ChatRequest(
                        listOf(ChatMessage("user", "Hi")),
                        modelConfigId = model,
                        params = mapOf(
                            "reasoning_param" to "reasoning_effort",
                            "reasoning_level" to level,
                            "max_tokens" to 1,
                        ),
                    ),
                )
                supported += level
            } catch (e: Exception) {
                val msg = e.message ?: e.javaClass.simpleName
                return when {
                    msg.contains("HTTP 400") || msg.contains("HTTP 404") || msg.contains("HTTP 422") -> {
                        // 该档位不支持：已收进的 supported 保留，停止后续
                        Result(model, supported, "ok", "在 $level 处不支持")
                    }
                    msg.contains("HTTP 401") || msg.contains("HTTP 403") ->
                        Result(model, supported, "auth_error", msg.take(160))
                    else -> Result(model, supported, "error", msg.take(160))
                }
            }
        }
        return Result(model, supported, "ok")
    }
}