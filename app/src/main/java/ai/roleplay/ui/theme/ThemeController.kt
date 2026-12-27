package ai.roleplay.ui.theme

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

/**
 * 主题运行时（任务书 14.27 / P4 高级 UI 自定义）：
 * 强调色 8 色板 + 深浅模式覆盖，SharedPreferences 持久化。
 */
object ThemeController {
    val ACCENTS = listOf(
        "珊瑚红" to Color(0xFFE05D4B),
        "琥珀" to Color(0xFFDE9A3A),
        "青" to Color(0xFF2FA98C),
        "黛蓝" to Color(0xFF5B8DEF),
        "紫" to Color(0xFF8F6FE8),
        "绿" to Color(0xFF4CAF7D),
        "粉" to Color(0xFFE86FA8),
        "金" to Color(0xFFD4A94A),
    )

    // P3-14：持久化用稳定键（system/dark/light），UI 展示中文标签。
    val MODES = listOf("system" to "跟随系统", "dark" to "深色", "light" to "浅色")

    var accentColor by mutableStateOf(Color(0xFFE05D4B))
        private set
    var mode by mutableStateOf("system")
        private set

    private const val PREF = "theme_prefs"
    private const val KEY_ACCENT = "accent"
    private const val KEY_MODE = "mode"

    fun load(context: Context) {
        val p = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val accentIdx = p.getInt(KEY_ACCENT, 0).coerceIn(0, ACCENTS.size - 1)
        accentColor = ACCENTS[accentIdx].second
        // 兼容旧版中文字符串持久值。
        mode = when (p.getString(KEY_MODE, "system")) {
            "深色", "dark" -> "dark"
            "浅色", "light" -> "light"
            else -> "system"
        }
    }

    fun setAccent(context: Context, index: Int) {
        val p = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        p.edit().putInt(KEY_ACCENT, index).apply()
        accentColor = ACCENTS[index.coerceIn(0, ACCENTS.size - 1)].second
    }

    fun setMode(context: Context, m: String) {
        val p = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        // 兼容直接传中文标签的旧调用。
        val key = when (m) {
            "深色" -> "dark"
            "浅色" -> "light"
            "跟随系统" -> "system"
            else -> m
        }
        p.edit().putString(KEY_MODE, key).apply()
        mode = key
    }
}
