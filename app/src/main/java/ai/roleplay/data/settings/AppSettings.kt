package ai.roleplay.data.settings

import android.content.Context
import org.json.JSONObject

/** 轻量应用设置（SharedPreferences）。仅保存非敏感开关/偏好。 */
class AppSettings(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences("roleplay_settings", Context.MODE_PRIVATE)

    /** 用户画像（RP：让 AI 知道用户是谁，注入系统提示词）。 */
    data class Persona(
        val name: String = "",
        val gender: String = "",
        val identity: String = "",
        val relation: String = "",
        val extra: String = "",
    ) {
        fun isEmpty(): Boolean =
            name.isBlank() && gender.isBlank() && identity.isBlank() && relation.isBlank() && extra.isBlank()

        /** 注入提示词的单行文本（跳过空字段）。 */
        fun toPrompt(): String = buildString {
            if (name.isNotBlank()) append("姓名：").append(name.trim()).append("；")
            if (gender.isNotBlank()) append("性别：").append(gender).append("；")
            if (identity.isNotBlank()) append("身份：").append(identity.trim()).append("；")
            if (relation.isNotBlank()) append("与角色关系：").append(relation.trim()).append("；")
            if (extra.isNotBlank()) append("补充：").append(extra.trim())
        }.trimEnd('；')
    }

    /** 作者注释（OOC 防偏离）：注入 RP 请求尾部 system 消息；空=禁用。 */
    var authorNote: String
        get() = prefs.getString(KEY_AUTHOR_NOTE, "") ?: ""
        set(value) = prefs.edit().putString(KEY_AUTHOR_NOTE, value).apply()

    var persona: Persona
        get() = runCatching {
            val o = JSONObject(prefs.getString(KEY_PERSONA, "").orEmpty())
            Persona(
                name = o.optString("name"), gender = o.optString("gender"),
                identity = o.optString("identity"), relation = o.optString("relation"),
                extra = o.optString("extra"),
            )
        }.getOrDefault(Persona())
        set(value) = prefs.edit().putString(
            KEY_PERSONA,
            JSONObject()
                .put("name", value.name).put("gender", value.gender)
                .put("identity", value.identity).put("relation", value.relation)
                .put("extra", value.extra)
                .toString(),
        ).apply()

    var memoryAutoExtract: Boolean
        get() = prefs.getBoolean(KEY_MEMORY_AUTO, false)
        set(value) = prefs.edit().putBoolean(KEY_MEMORY_AUTO, value).apply()

    var autoUpdateWorldState: Boolean
        get() = prefs.getBoolean(KEY_STATE_AUTO, false)
        set(value) = prefs.edit().putBoolean(KEY_STATE_AUTO, value).apply()

    var autoUpdateRelationship: Boolean
        get() = prefs.getBoolean(KEY_REL_AUTO, false)
        set(value) = prefs.edit().putBoolean(KEY_REL_AUTO, value).apply()

    /** W0-05b：诊断模式——prompt_builds 保存完整请求正文（隐私敏感；默认关闭只存摘要）。 */
    var diagKeepFullPrompts: Boolean
        get() = prefs.getBoolean(KEY_DIAG_FULL_PROMPTS, false)
        set(value) = prefs.edit().putBoolean(KEY_DIAG_FULL_PROMPTS, value).apply()

    /** T-FOLDSYS：代码块自动折叠阈值（行数）；启动与设置页改动时同步到 FoldParser.codeMaxLines。 */
    var foldCodeLines: Int
        get() = prefs.getInt(KEY_FOLD_CODE_LINES, 40)
        set(value) = prefs.edit().putInt(KEY_FOLD_CODE_LINES, value.coerceIn(5, 400)).apply()

    /** 自动提取使用的模型配置 id；null = 跟随会话模型。 */
    var extractModelConfigId: String?
        get() = prefs.getString(KEY_EXTRACT_MODEL, null)
        set(value) = prefs.edit().putString(KEY_EXTRACT_MODEL, value).apply()

    /** 导出/导入用（不含敏感信息）。 */
    fun exportMap(): Map<String, Any?> = mapOf(
        "memoryAutoExtract" to memoryAutoExtract,
        "autoUpdateWorldState" to autoUpdateWorldState,
        "autoUpdateRelationship" to autoUpdateRelationship,
        "extractModelConfigId" to extractModelConfigId,
        "foldCodeLines" to foldCodeLines,
        "diagKeepFullPrompts" to diagKeepFullPrompts,
    )

    fun importMap(map: Map<String, Any?>) {
        (map["memoryAutoExtract"] as? Boolean)?.let { memoryAutoExtract = it }
        (map["autoUpdateWorldState"] as? Boolean)?.let { autoUpdateWorldState = it }
        (map["autoUpdateRelationship"] as? Boolean)?.let { autoUpdateRelationship = it }
        if (map.containsKey("extractModelConfigId")) {
            extractModelConfigId = map["extractModelConfigId"] as? String
        }
        (map["foldCodeLines"] as? Number)?.let { foldCodeLines = it.toInt() }
        (map["diagKeepFullPrompts"] as? Boolean)?.let { diagKeepFullPrompts = it }
    }

    companion object {
        private const val KEY_DIAG_FULL_PROMPTS = "diag_keep_full_prompts"
        private const val KEY_FOLD_CODE_LINES = "fold_code_lines"
        private const val KEY_MEMORY_AUTO = "memory_auto_extract"
        private const val KEY_STATE_AUTO = "auto_update_world_state"
        private const val KEY_REL_AUTO = "auto_update_relationship"
        private const val KEY_EXTRACT_MODEL = "extract_model_config_id"
        private const val KEY_PERSONA = "persona"
        private const val KEY_AUTHOR_NOTE = "author_note"
    }
}
