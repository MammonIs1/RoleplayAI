package ai.roleplay.ui.components.rendering

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp
import org.json.JSONObject

/**
 * 表格默认模板（用户要求：默认模板可在设置中调整；AI 内容指定样式时优先内容——
 * 内容级样式由内联颜色指令/HTML 白名单承载，见 InlineSpans 与 HTML 渲染任务）。
 * SP 持久化 + 全局状态（设置页改动即时生效）。
 */
data class TableStyle(
    val borders: Boolean = true,   // 内外边框
    val borderTone: Int = 0,       // 0=浅灰 1=标准 2=强调色
    val fontSize: Int = 1,         // 0=小12sp 1=标准13.5sp 2=大15sp
    val headerStyle: Int = 0,      // 0=浅灰底 1=强调浅底 2=无底色
    val hAlign: Int = 0,           // 0=左 1=中 2=右 3=正文两端对齐（排版规范：仅多行正文 justify）
    val vAlign: Int = 0,           // 0=顶 1=中 2=底
) {
    fun toJson(): String = JSONObject()
        .put("borders", borders).put("borderTone", borderTone)
        .put("fontSize", fontSize).put("headerStyle", headerStyle)
        .put("hAlign", hAlign).put("vAlign", vAlign)
        .toString()

    companion object {
        fun fromJson(raw: String?): TableStyle = runCatching {
            val o = JSONObject(raw ?: "{}")
            TableStyle(
                borders = o.optBoolean("borders", true),
                borderTone = o.optInt("borderTone", 0),
                fontSize = o.optInt("fontSize", 1),
                headerStyle = o.optInt("headerStyle", 0),
                hAlign = o.optInt("hAlign", 0),
                vAlign = o.optInt("vAlign", 0),
            )
        }.getOrDefault(TableStyle())
    }
}

object TableStyleController {
    private const val PREFS = "roleplay_settings"
    private const val KEY = "table_style"

    var style by mutableStateOf(TableStyle())
        private set

    fun load(context: Context) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        style = TableStyle.fromJson(prefs.getString(KEY, null))
    }

    fun set(context: Context, transform: (TableStyle) -> TableStyle) {
        style = transform(style)
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY, style.toJson()).apply()
    }

    /** 边框颜色（按 tone + 主题 onSurface/primary 派生）。 */
    fun gridColor(onSurface: Color, primary: Color): Color = when (style.borderTone) {
        1 -> onSurface.copy(alpha = 0.30f)
        2 -> primary.copy(alpha = 0.45f)
        else -> onSurface.copy(alpha = 0.14f)
    }

    /** 表头底色（headerStyle + 主题派生）。 */
    fun headerBackground(surfaceVariant: Color, primaryContainer: Color): Color? = when (style.headerStyle) {
        1 -> primaryContainer.copy(alpha = 0.35f)
        2 -> null
        else -> surfaceVariant
    }

    /** 正文字号。 */
    fun bodyFontSize(): androidx.compose.ui.unit.TextUnit = when (style.fontSize) {
        0 -> 12.sp
        2 -> 15.sp
        else -> 13.5.sp
    }

    /** 表头字号（比正文大半号）。 */
    fun headerFontSize(): androidx.compose.ui.unit.TextUnit = when (style.fontSize) {
        0 -> 12.5.sp
        2 -> 15.5.sp
        else -> 14.sp
    }
}