package ai.roleplay.ui.theme

import ai.roleplay.ui.components.rendering.*
import ai.roleplay.ui.chat.speakerColor
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.compose.material3.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import java.io.File
import java.lang.reflect.Proxy
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Test

// File name and key are both observed. apply() is instantaneous here, no Android storage or queues.
private typealias Store = MutableMap<String, Any>
private class Pocket(val state: Store = mutableMapOf()) : ContextWrapper(null) {
    val writes = mutableListOf<String>()
    override fun getApplicationContext() = this
    override fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
        check(mode == 0)
        fun editor(): SharedPreferences.Editor {
            val buffer = mutableMapOf<String, Any>()
            val e = SharedPreferences.Editor::class.java
            return Proxy.newProxyInstance(e.classLoader, arrayOf(e)) { self, method, args ->
                when (method.name) {
                    "putInt", "putString" -> { buffer["$name/${args[0]}"] = args[1]; self }
                    "apply" -> { state.putAll(buffer); writes += buffer.keys.single(); null }
                    else -> error(method.name)
                }
            } as SharedPreferences.Editor
        }
        val p = SharedPreferences::class.java
        return Proxy.newProxyInstance(p.classLoader, arrayOf(p)) { _, method, args ->
            when (method.name) {
                "getInt", "getString" -> state["$name/${args[0]}"] ?: args[1]
                "edit" -> editor()
                else -> error(method.name)
            }
        } as SharedPreferences
    }
    fun read() { ThemeController.load(this); TableStyleController.load(this) }
}

private class Choice(val context: Pocket) {
    var accentIdx = @@INDEX@@
    var mode = ThemeController.mode
    fun pick(i: Int) { @@CLICK@@ }
    fun lighting(key: String) { @@MODE@@ }
    fun head(i: Int) { @@HEADER@@ }
    fun marks() = listOf(accentIdx, mode, TableStyleController.style.headerStyle)
}

@@SCHEMES@@
private fun theme(systemDark: Boolean, darkThemeOverride: Boolean? = null): Pair<Boolean, ColorScheme> {
@@THEME@@
    return darkTheme to scheme
}
private fun semantic(isDark: Boolean, scheme: ColorScheme, name: String?): Color? {
@@SEMANTIC@@
}
private fun palette(scheme: ColorScheme): List<Color> {
@@CHART@@
}
private fun hexLiteral(v: String): Int {
    require(v.matches(Regex("#[0-9a-fA-F]{6}")))
    return (0xff000000L or v.drop(1).toLong(16)).toInt()
}
@@SPANS@@

private fun Color.argb() = toArgb().toUInt().toString(16).padStart(8, '0')
private fun data(n: Int, swap: Boolean): ChartSpec {
    val series = (1..n).joinToString { i ->
        val value = when {
            !swap -> i
            i == 1 -> n
            i == n -> 1
            else -> i
        }
        """{"name":"渡口$i","values":[$value,$value]}"""
    }
    val raw = "```chart\n" + """{"type":"line","categories":["早","晚"],"series":[$series]}""" + "\n```"
    val seg = FoldParser.parse(raw, "lines").single()
    check(seg.kind == FoldParser.Kind.CHART)
    return checkNotNull(parseChartSpec(seg.rawText)).also {
        check(it.type == "line" && it.series.size == n && it.categories == listOf("早", "晚"))
    }
}
private val charts = listOf(8, 9).flatMap { listOf(data(it, false), data(it, true)) }
private val example = """|渡口|时间|通行|
|---|---|---|
|[北渡](dock)|09:30|[color=#F6F6F7]不[/color]开船|
|南渡|11:30|[color=#D4A94A]待定[/color]|"""
private val cells = (FoldParser.parse(example, "notice").single().also {
    check(it.kind == FoldParser.Kind.TABLE && !it.autoCollapse)
}.table as TableBlock.Ready).table.rows

private fun observe(systemDark: Boolean): JSONObject {
    val (dark, s) = theme(systemDark)
    val accent = s.primary
    val paper = s.background
    val dock = s.surfaceColorAtElevation(2.dp)
    val panel = s.surfaceColorAtElevation(6.dp)
    val scrim = if (systemDark) Color(0x801B1B1B) else Color(0xE6FFFFFF)
    val nav = scrim.compositeOver(paper)
    val ideal = if (dark) Color.White else Color.Black
    val pairs = JSONObject()
    fun pair(k: String, fg: Color, bg: Color) {
        check(bg.alpha == 1f && !pairs.has(k))
        val a = fg.compositeOver(bg)
        val x = a.luminance() + .05f
        val y = bg.luminance() + .05f
        pairs.put(k, JSONArray(listOf(a.argb(), bg.argb(), maxOf(x, y) / minOf(x, y))))
    }
    fun wash(c: Color, amount: Float, bg: Color = paper) = c.copy(alpha = amount).compositeOver(bg)
    pair("rim", s.onSurface, accent)
    pair("send", s.onPrimary, accent)
    pair("stop", Color.White, s.error)
    pair("notice", accent, dock)
    pair("stats", s.onSurfaceVariant, dock)
    pair("chosen", accent, panel)
    pair("unchosen", s.onSurfaceVariant, panel)
    pair("pin", accent, paper)
    pair("nav26", ideal, nav)
    pair("statusPaper", ideal, paper)
    pair("statusSurface", ideal, s.surface)
    for (hit in listOf(false, true)) {
        val base = if (hit) wash(accent, .10f) else paper
        for ((kind, ink) in listOf("cite" to accent, "missing" to s.error)) {
            pair(kind + if (hit) "Hit" else "", ink, wash(ink, .12f, base))
        }
    }
    for (kind in listOf("success", "warning", "danger", "info", "accent", "#D4A94A")) {
        val ink = checkNotNull(semantic(systemDark, s, kind))
        pair(kind, ink, wash(ink, .12f))
    }
    for (name in "甲乙丙丁戊己庚辛壬癸") {
        val ink = speakerColor(name.toString())
        pair("avatar$name", ink, wash(ink, .16f))
    }
    val link = InlineSpans.build(cells[0][0], accent)
    check(link == WithHex.build(cells[0][0], accent) && link.text == "北渡")
    check(link.spanStyles.single().item.textDecoration == TextDecoration.Underline)
    pair("tableLink", link.spanStyles.single().item.color, paper)
    val no = WithHex.build(cells[0][2], accent)
    val pending = WithHex.build(cells[1][2], accent)
    check(no.text == "不开船" && no.spanStyles.first().end == 1 && no.spanStyles.last().item.color == Color.Unspecified)
    check(pending.text == "待定")
    pair("prefix", no.spanStyles.first().item.color, paper)
    pair("suffix", s.onSurface, paper)
    pair("fixed", pending.spanStyles.single().item.color, paper)
    val style = TableStyleController.style
    val proposed = TableStyleController.headerBackground(s.surfaceVariant, s.primaryContainer)
    val printed = if (style.headerStyle == 2) "none" else @@PAPER@@
    val series = palette(s)
    pair("line", series.first(), wash(s.surfaceVariant, .25f))
    val traces = charts.map { spec -> spec.series.mapIndexed { i, line ->
        listOf(line.name, series[i % series.size].argb(), line.values)
    } }
    return JSONObject().put("dark", dark).put("ink", accent.argb()).put("pairs", pairs)
        .put("header", proposed?.argb() ?: "none").put("printed", printed).put("traces", traces)
}

class GoldTest {
    @Test fun checkJourney() {
        val rows = JSONArray()
        val modes = ThemeController.MODES.map { it.first }
        for (i in ThemeController.ACCENTS.indices) for (key in modes) for (h in 0..2) {
            val p = Pocket()
            p.read()
            val ui = Choice(p)
            check(ui.marks() == listOf(0, "system", 0))
            ui.pick(i)
            check(ui.marks() == listOf(i, "system", 0))
            ui.lighting(key)
            check(ui.marks() == listOf(i, key, 0))
            ui.head(h)
            val choice = ui.marks()
            val disk = p.state.toMutableMap()
            val old = listOf(false, true).map { observe(it) }
            check(p.state == disk)
            // Reset singletons to different values before a fresh read, including on default cases.
            val other = Choice(Pocket())
            other.pick((i + 1) % 8); other.lighting(if (key == "dark") "light" else "dark"); other.head((h + 1) % 3)
            val fresh = Pocket(disk)
            fresh.read()
            val restored = Choice(fresh).marks()
            val now = listOf(false, true).map { observe(it) }
            check(fresh.writes.isEmpty() && disk == p.state)
            rows.put(JSONObject().put("choice", choice).put("restored", restored).put("writes", p.writes)
                .put("prefs", JSONObject(p.state)).put("old", old).put("now", now))
        }
        val legacy = listOf(-1, 8).flatMap { n -> listOf("深色", "浅色", "跟随系统", "?").map { key ->
            val p = Pocket(mutableMapOf("theme_prefs/accent" to n, "theme_prefs/mode" to key))
            p.read(); check(p.writes.isEmpty()); Choice(p).marks()
        } }
        val output = JSONObject().put("rows", rows).put("legacy", legacy)
            .put("names", ThemeController.ACCENTS.map { it.first })
            .put("raw", wrapTableText(cells[0][2], 100f) { it.length.toFloat() }.single())
        File("gold.json").writeText(output.toString())
    }
}
