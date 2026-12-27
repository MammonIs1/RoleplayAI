package ai.roleplay.data.provider

import org.json.JSONArray
import org.json.JSONObject

/**
 * 思考档位能力（docs/providers.md §7）。
 *
 * OpenAI 兼容生态没有统一的「能力查询端点」，业界做法（含 DSH）：
 * 已知家族静态检测 + 用户手动修正（capabilities_json 覆盖）。检测规则按模型 id：
 * - GLM（智谱）      → thinking: {type: enabled/disabled}
 * - Qwen3           → enable_thinking: true/false
 * - OpenAI o/gpt-5  → reasoning_effort: low/medium/high（off=不发）
 * - OpenRouter 风格 claude → reasoning: {effort: …}
 * - 恒开思考（deepseek-reasoner / *thinking* / qwq）→ 无参数，返回必含推理
 * - 其他 → 不发参数（避免破坏未知供应商）
 */
object ReasoningSpecs {

    /** mode: none=不支持 | always=恒开 | toggle=开关 | effort=档位 */
    data class Spec(
        val mode: String,
        val param: String? = null,
        val levels: List<String> = emptyList(),
    )

    val NONE = Spec("none")
    val ALWAYS = Spec("always")
    val TOGGLE_THINKING = Spec("toggle", "thinking")
    val TOGGLE_ENABLE_THINKING = Spec("toggle", "enable_thinking")
    val EFFORT_STANDARD = Spec("effort", "reasoning_effort", listOf("low", "medium", "high", "xhigh", "max"))
    val EFFORT_OPENROUTER = Spec("effort", "reasoning", listOf("low", "medium", "high", "xhigh", "max"))

    /** 模型 id → 思考能力（纯函数，单测覆盖）。 */
    fun detect(modelId: String): Spec {
        val id = modelId.lowercase()
        return when {
            "glm" in id -> TOGGLE_THINKING
            "qwen3" in id || id.startsWith("qwen") || "qwq" in id -> TOGGLE_ENABLE_THINKING
            ALWAYS_ON.any { it in id } -> ALWAYS
            EFFORT_STANDARD_ID.containsMatchIn(id) -> EFFORT_STANDARD
            "claude" in id -> EFFORT_OPENROUTER
            else -> NONE
        }
    }

    /** capabilitiesJson 覆盖优先，否则自动检测（纯函数，单测覆盖）。 */
    fun fromCapabilities(capabilitiesJson: String, modelId: String): Spec {
        val override = runCatching {
            val obj = JSONObject(capabilitiesJson)
            val mode = obj.optString("reasoning_mode", "")
            if (mode.isEmpty()) return@runCatching null
            val param = obj.optString("reasoning_param", "").ifBlank { null }
            val levels = obj.optJSONArray("reasoning_levels")?.let { a ->
                (0 until a.length()).map { a.getString(it) }
            } ?: emptyList()
            Spec(mode, param, levels)
        }.getOrNull()
        return override ?: detect(modelId)
    }

    /** 把覆盖写入 capabilitiesJson（编辑器保存用）。 */
    fun writeOverride(capabilitiesJson: String, spec: Spec?): String {
        val obj = runCatching { JSONObject(capabilitiesJson) }.getOrDefault(JSONObject())
        if (spec == null) {
            obj.remove("reasoning_mode")
            obj.remove("reasoning_param")
            obj.remove("reasoning_levels")
        } else {
            obj.put("reasoning_mode", spec.mode)
            spec.param?.let { obj.put("reasoning_param", it) } ?: obj.remove("reasoning_param")
            if (spec.levels.isNotEmpty()) {
                obj.put("reasoning_levels", JSONArray(spec.levels))
            } else {
                obj.remove("reasoning_levels")
            }
        }
        return obj.toString()
    }

    private val ALWAYS_ON = listOf("deepseek-reasoner", "thinking", "qwq")
    private val EFFORT_STANDARD_ID = Regex("(^|/)(o[134]([-.]|$)|gpt-5)")
}