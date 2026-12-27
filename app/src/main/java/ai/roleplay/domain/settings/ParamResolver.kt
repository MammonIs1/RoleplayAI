package ai.roleplay.domain.settings

import org.json.JSONObject

/**
 * T-CONFARCH：生成参数统一解析（DECISIONS D1 优先级）。
 *
 * 低 → 高：模型配置 < 应用默认 < 角色/Agent < 对话 < 单次请求覆盖。
 * null / JSONObject.NULL 一律跳过（null = 不覆盖，而非删除——与历史行为一致）。
 * reasoning_param / reasoning_level 独立于合并链，最后写入。
 *
 * 修复背景：旧代码四处重复组装且「角色 genParams 压过会话 temperature」（与 D1 相反），
 * 现统一收敛到本函数（纯函数，可单测）。
 */
object ParamResolver {

    data class Inputs(
        /** 模型配置参数（resolved.params，最低优先级）。 */
        val modelParams: Map<String, Any?> = emptyMap(),
        /** 应用默认参数（app_defaults 表；未配置时为空）。 */
        val appDefaults: Map<String, Any?> = emptyMap(),
        /** 角色/Agent genParamsJson 解析结果。 */
        val characterGenParams: Map<String, Any?> = emptyMap(),
        /** 对话级覆盖（会话 temperature 等；只放非 null 值）。 */
        val conversationOverrides: Map<String, Any?> = emptyMap(),
        /** 单次请求覆盖（下一跳即失效；一期预留）。 */
        val requestOverride: Map<String, Any?> = emptyMap(),
        /** 思考参数名（spec.param）。 */
        val reasoningParam: String? = null,
        /** 生效思考档位。 */
        val reasoningLevel: String? = null,
    )

    fun assemble(inp: Inputs): MutableMap<String, Any?> {
        val out = LinkedHashMap<String, Any?>()
        fun putAll(map: Map<String, Any?>) {
            map.forEach { (k, v) ->
                if (v == null || v === JSONObject.NULL) return@forEach
                out[k] = v
            }
        }
        putAll(inp.modelParams)
        putAll(inp.appDefaults)
        putAll(inp.characterGenParams)
        putAll(inp.conversationOverrides)
        putAll(inp.requestOverride)
        inp.reasoningParam?.let { out["reasoning_param"] = it }
        inp.reasoningLevel?.let { out["reasoning_level"] = it }
        return out
    }

    /** genParamsJson / 任意 JSON 对象字符串 → Map（过滤 null/NULL 值）。 */
    fun fromJson(json: String?): Map<String, Any?> =
        runCatching {
            val o = JSONObject(json ?: "{}")
            buildMap {
                o.keys().forEach { k ->
                    val v = o.opt(k)
                    if (v != null && v !== JSONObject.NULL) put(k, v)
                }
            }
        }.getOrDefault(emptyMap())

    /** 对话级 temperature 覆盖（null=不覆盖）。 */
    fun conversationTemperature(temperature: Double?): Map<String, Any?> =
        temperature?.let { mapOf<String, Any?>("temperature" to it) } ?: emptyMap()
}