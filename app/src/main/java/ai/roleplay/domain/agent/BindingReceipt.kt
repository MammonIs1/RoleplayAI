package ai.roleplay.domain.agent

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** 只记录已落库的登记身份。ordinal 是 run 内逐次工具调用序号，不是模型轮次。 */
data class BindingStep(val ordinal: Int, val toolName: String, val stepId: String) {
    val toolKind = toolName.replace(NON_ALNUM, "").lowercase().take(12).ifBlank { "tool" }
    val refName = "turn$ordinal${toolKind}0"
    val bindingId = "b-$refName-$stepId"

    private companion object {
        val NON_ALNUM = Regex("[^a-zA-Z0-9]")
    }
}

/**
 * 一次成功 W2 答复的版本收据。协议见 specs/05 §14。
 * 不读模型正文、不存工具正文。仅作本地关系一致性检查，不认证备份的真伪。
 */
internal data class BindingReceipt(
    val conversationId: String,
    val messageId: String,
    val versionId: String,
    val agentId: String,
    val characterId: String?,
    val runId: String,
    val loops: Int,
    val steps: List<BindingStep>,
) {
    /** v1 固定格式；不支持的历史/外部 ID 或过多步骤只放弃绑定，不阻止保存回复。 */
    fun encode(): String? {
        if (loops !in 0..64 || steps.size > MAX_STEPS || (loops == 0 && steps.isNotEmpty())) return null
        if (listOf(conversationId, messageId, versionId, agentId, runId).any { !ID.matches(it) }) return null
        if (characterId != null && !ID.matches(characterId)) return null
        val records = JSONArray()
        var previous = 0
        val seen = mutableSetOf<String>()
        for (step in steps) {
            if (step.ordinal <= previous || !ID.matches(step.stepId) || !TOOL.matches(step.toolName) ||
                !seen.add(step.stepId)) return null
            records.put(JSONArray().put(step.ordinal).put(step.toolName).put(step.stepId))
            previous = step.ordinal
        }
        val source = JSONArray().put(conversationId).put(messageId).put(versionId)
            .put(agentId).put(characterId.orEmpty()).put(records)
        // 固定键顺序 + 数组位置；不依赖 Android/JVM 的 JSONObject 枚举顺序。
        return """{"runId":${JSONObject.quote(runId)},"agentStatus":"success","toolLoops":$loops,"bindingV1":$source}"""
    }

    companion object {
        const val MAX_STEPS = 64
        private val ID = Regex("[A-Za-z0-9_.:-]{1,128}") // 群聊可用 char:<id>
        private val TOOL = Regex("[A-Za-z0-9_.-]{1,64}")

        fun decode(raw: String): BindingReceipt? {
            // 导入的 metadata 不可信；先限制解析器栈深。v1 的字串本身不可能包含括号或转义。
            if (raw.length > 16_384 || !raw.contains("\"bindingV1\"")) return null
            var depth = 0
            var quoted = false
            for (c in raw) {
                when (c) {
                    '"' -> quoted = !quoted
                    '[', '{' -> if (quoted || ++depth > 4) return null
                    ']', '}' -> if (quoted || --depth < 0) return null
                    in 'a'..'z', in 'A'..'Z', in '0'..'9', '_', '.', ':', '-', ',' -> Unit
                    else -> return null
                }
            }
            if (quoted || depth != 0) return null
            return try {
                val meta = JSONObject(raw)
                val source = meta.getJSONArray("bindingV1")
                val records = source.getJSONArray(5)
                if (records.length() > MAX_STEPS) return null
                val steps = List(records.length()) { index ->
                    val step = records.getJSONArray(index)
                    BindingStep(step.getInt(0), step.getString(1), step.getString(2))
                }
                BindingReceipt(
                    source.getString(0), source.getString(1), source.getString(2), source.getString(3),
                    source.getString(4).ifEmpty { null }, meta.getString("runId"), meta.getInt("toolLoops"), steps,
                ).takeIf { it.encode() == raw } // 拒绝重复键、类型强转、额外字段和尾随内容
            } catch (_: JSONException) {
                null
            }
        }
    }
}
