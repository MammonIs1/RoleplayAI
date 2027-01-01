package ai.roleplay.ui.components.rendering

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.lifecycle.*
import java.awt.Font
import java.awt.RenderingHints
import java.awt.font.FontRenderContext
import java.awt.geom.Line2D
import java.awt.geom.Rectangle2D
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.imageio.ImageIO
import kotlin.math.max
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Test

// Rebind only the Android graphics calls of the extracted renderer. Not Android pixels.
private object Rgb {
    const val WHITE = -1
    fun parseColor(s: String): Int {
        require(Regex("#[0-9A-Fa-f]{6}([0-9A-Fa-f]{2})?").matches(s))
        return (if (s.length == 7) "FF" + s.drop(1) else s.drop(1)).toLong(16).toInt()
    }
}
private object Typeface {
    val DEFAULT_BOLD = Font.BOLD
    const val MONOSPACE = -1
}
private class Paint(val flags: Int = 0) {
    companion object {
        const val ANTI_ALIAS_FLAG = 1
        val face = Font.createFonts(File(System.getenv("PROOF_FONT") ?: "/system/fonts/NotoSansCJK-Regular.ttc"))
            .first { it.fontName.endsWith("SC") || it.fontName.contains("SC Regular") }
        val metrics = FontRenderContext(null, true, true)
    }
    var textSize = 0f; var color = 0; var strokeWidth = 1f; var typeface = Font.PLAIN
    val font: Font get() = when (typeface) {
        Typeface.MONOSPACE -> Font("Monospaced", Font.PLAIN, 1).deriveFont(textSize)
        else -> face.deriveFont(typeface, textSize)
    }
    fun measureText(s: String): Float = font.getStringBounds(s, metrics).width.toFloat()
}
private class Bitmap(w: Int, h: Int) {
    enum class Config { ARGB_8888 }
    companion object {
        var allocated = 0; var released = 0
        fun createBitmap(w: Int, h: Int, config: Config): Bitmap {
            check(config == Config.ARGB_8888 && w in 1..8192 && h in 1..8192 && w.toLong() * h <= 4194304)
            allocated++
            return Bitmap(w, h)
        }
    }
    val image = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
    val g = image.createGraphics().apply {
        setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON)
    }
    val draws = JSONArray()
    fun recycle() { g.dispose(); image.flush(); released++ }
}
private class Canvas(val bmp: Bitmap) {
    val g = bmp.g
    fun drawColor(color: Int) {
        g.color = java.awt.Color(color, true); g.fillRect(0, 0, bmp.image.width, bmp.image.height)
    }
    fun drawRect(l: Float, t: Float, r: Float, b: Float, p: Paint) {
        g.color = java.awt.Color(p.color, true); g.fill(Rectangle2D.Float(l, t, r-l, b-t))
    }
    fun drawLine(x: Float, y: Float, x1: Float, y1: Float, p: Paint) {
        g.color = java.awt.Color(p.color, true); g.stroke = java.awt.BasicStroke(p.strokeWidth)
        g.draw(Line2D.Float(x, y, x1, y1))
    }
    fun drawText(s: String, x: Float, y: Float, p: Paint) {
        check(p.font.canDisplayUpTo(s) == -1)
        bmp.draws.put(JSONArray(listOf(s, x, y, p.textSize, p.typeface, p.color)))
        g.color = java.awt.Color(p.color, true); g.font = p.font; g.drawString(s, x, y)
    }
}
private object Desktop {
@@RENDER@@
}
@@SPANS@@

private class Page : LifecycleOwner {
    override val lifecycle = LifecycleRegistry.createUnsafe(this)
}

// Interlock the last compression/commit interval. Neither a device nor a real path is used.
private class Memory(val mode: String) : PendingPng {
    val stream = ByteArrayOutputStream()
    val reached = CompletableDeferred<Unit>()
    val release = CountDownLatch(1)
    var commits = 0; var discards = 0
    fun stop(point: String) {
        if (mode == point) { reached.complete(Unit); check(release.await(20, TimeUnit.SECONDS)) }
    }
    override fun open() = stream
    override fun publish(): String {
        commits++; stop("committed"); return "memory"
    }
    override fun discard() { discards++ }
}

private fun BufferedImage.pixels() = getRGB(0, 0, width, height, null, 0, width)
private class Sheet(val source: String, val style: TableStyle, val scale: Float) {
    val record = JSONObject().put("source", source).put("style", style.toJson()).put("scale", scale)
    var pixels = intArrayOf()
    lateinit var table: ParsedTable
    suspend fun load(route: String) {
        val seed = if (route == "chat") "chat:m:7" else "canvas:c:m:7"
        val load = FoldLoad(source, seed, FoldParser.codeMaxLines)
        val pending = (load.page as FoldPage.Loading).text
        load.load()
        val segment = (load.page as FoldPage.Ready).segments.single { it.kind == FoldParser.Kind.TABLE }
        val out = JSONObject().put("pending", pending).put("raw", segment.rawText).put("seed", segment.blockSeed)
            .put("fold", segment.autoCollapse)
        record.put(route, out)
        val block = segment.table
        if (block is TableBlock.Limited) { out.put("limited", block.notice); return }
        val current = (block as TableBlock.Ready).table
        if (::table.isInitialized) check(table == current) else table = current
        val rows = listOf(current.headers) + current.rows
        out.put("grid", JSONArray(rows))
        val link = Color(0xff785901)
        val cells = rows.map { row -> row.map { s ->
            val span = HexSpans.build(s, link)
            if ("[color=" !in s) check(InlineSpans.build(s, link) == span)
            JSONObject().put("text", span.text).put("runs", JSONArray(span.spanStyles.map { r ->
                val st = r.item
                listOf(r.start, r.end, st.color.takeIf { it != Color.Unspecified }?.toArgb() ?: 0,
                    st.fontWeight == FontWeight.Bold, st.textDecoration == TextDecoration.Underline,
                    st.textDecoration == TextDecoration.LineThrough, st.fontFamily == FontFamily.Monospace)
            }))
        } }
        out.put("cells", JSONArray(cells))
        out.put("align", JSONArray(current.headers.indices.map {
            TableLayoutEngine.columnAlign(current, it, false, style.hAlign).toString()
        }))
    }
    suspend fun save(mode: String) = coroutineScope {
        if (!::table.isInitialized) { record.put("result", "limited"); return@coroutineScope }
        val host = Page()
        val page = host.lifecycle
        page.currentState = if (mode == "gone") Lifecycle.State.STARTED else Lifecycle.State.RESUMED
        val memory = Memory(mode)
        val before = Bitmap.allocated; val returned = Bitmap.released
        val caller = Thread.currentThread()
        var result = "cancelled"
        var problem: Throwable? = null
        val owner = launch {
            val status = page.foregroundExport {
                pngGate.run { backgroundPng { checkpoint ->
                    check(Thread.currentThread() !== caller)
                    try { Desktop.exportTableImage(table, scale, style, checkpoint) { bitmap ->
                        record.put("draws", bitmap.draws)
                        val path = writePng(checkpoint, { memory }) { stream ->
                            val ok = ImageIO.write(bitmap.image, "png", stream)
                            memory.stop("encoded")
                            ok && mode != "failure"
                        }
                        if (path == null) PngResult.Failed else {
                            val back = ImageIO.read(memory.stream.toByteArray().inputStream())
                            check(back.width == bitmap.image.width && back.height == bitmap.image.height)
                            pixels = back.pixels()
                            check(pixels.contentEquals(bitmap.image.pixels()))
                            record.put("size", listOf(back.width, back.height)).put("roundtrip", true)
                            PngResult.Saved(path)
                        }
                    } } catch (e: CancellationException) { throw e }
                    catch (t: Throwable) { problem = t; throw t }
                } }
            }
            ensureActive()
            result = when (status) {
                is PngResult.Saved -> "saved"
                PngResult.Failed -> "failed"
                PngResult.TooLarge -> "limit"
                else -> error("unexpected slot status")
            }
        }
        if (mode == "committed" || mode == "encoded") {
            try {
                withTimeout(20000) { memory.reached.await() }
                page.currentState = Lifecycle.State.STARTED
                page.currentState = Lifecycle.State.RESUMED
                check(pngGate.run { error("second export started") } == PngResult.Busy)
                record.put("busy", true)
            } finally { memory.release.countDown() }
        }
        owner.join()
        problem?.let { throw it }
        check(host.lifecycle.observerCount == 0 && pngGate.run { PngResult.Failed } == PngResult.Failed)
        record.put("result", result).put("commit", memory.commits).put("discard", memory.discards)
            .put("allocated", Bitmap.allocated - before).put("released", Bitmap.released - returned)
    }
}

class ProofTest {
    @Test fun compare() = runBlocking {
        ImageIO.setUseCache(false)
        val log = JSONObject().put("font", Paint.face.fontName)
        val cases = JSONObject(); log.put("cases", cases)
        val nl = "\r\n"
        val red = "[color=#F6F6F7]不[/color]开船"
        val base = listOf("| 渡口 | 时刻 | 安排 | 潮高 | 依据 |", "| :--- | --- | --- | --- | --- |",
            "| 北渡 | 09:30 | $red | 2.5**米** | [公告](https://example.invalid/甲) |",
            "| 南渡 | 11:30 | ~~停航~~待定 | `2.6 m` | A\\|B |").joinToString(nl)
        suspend fun sample(id: String, raw: String = base, mode: String = "save",
                           style: TableStyle = TableStyle(), scale: Float = 2f): Sheet {
            val s = Sheet("表前一行$nl$nl$raw$nl${nl}表后一行", style, scale)
            s.load("chat"); s.load("canvas"); s.save(mode)
            cases.put(id, s.record); return s
        }
        fun differing(a: Sheet, b: Sheet): Int {
            check(a.pixels.isNotEmpty() && a.record.getJSONArray("size").similar(b.record.getJSONArray("size"))) {
                "no matched raster: ${a.record.optString("result")} ${a.record.opt("size")} vs ${b.record.optString("result")} ${b.record.opt("size")}"
            }
            return a.pixels.indices.count { a.pixels[it] != b.pixels[it] }
        }
        val first = sample("base")
        val target = sample("otherTarget", base.replace("invalid/甲", "invalid/乙"))
        val note = sample("outside", base.replace("/甲) |", "/甲) | 更正：开船 |"))
        val note2 = sample("opposite", base.replace("/甲) |", "/甲) | 更正：不开船 |"))
        log.put("targetPixels", differing(first, target)).put("outsidePixels", differing(first, note))
            .put("oppositePixels", differing(note, note2))
        sample("inside", base.replace("$red |", "$red；更正：开船 |"))
        sample("plain", base.replace(red, "不开船").replace("2.5**米**", "2.5米").replace("[公告](https://example.invalid/甲)", "公告"))
        sample("literal", base.replace(red, "`[不开船](北渡)`"))
        sample("strike", base.replace(red, "~~[不开船](北渡)~~"))
        sample("joined", base + nl + "另记 | 退票")
        sample("separate", base + nl + nl + "另记 | 退票")
        sample("uneven", base.replace(":--- | ---", ":---"))
        sample("short", base.substringBefore("| A\\|B"))
        sample("long", base.replace(red, "请看当天最后一次公告。".repeat(17) + "不开船"))
        sample("folded", base + (nl + "| 西渡 | 10:20 | 待定 | 3米 | 公告 |").repeat(13))
        sample("wide", base.replace("/甲) |", "/甲) |" + "尾".repeat(513) + "|"))
        sample("area", base + (nl + "| 西渡 | 10:20 | 待定 | 3米 | 公告 |").repeat(48), scale = 3.5f)
        sample("justify", style = TableStyle(hAlign=3, headerStyle=1, vAlign=2, fontSize=2))
        sample("units", base.replace("2.5**米**", "2.5秒").replace("`2.6 m`", "2.6秒"))
        sample("unitsBold", base.replace("2.5**米**", "2.5**秒**").replace("`2.6 m`", "2.6秒"))
        for (mode in listOf("gone", "encoded", "committed", "failure")) sample(mode, mode=mode)
        File("proof.json").writeText(log.toString())
    }
}
