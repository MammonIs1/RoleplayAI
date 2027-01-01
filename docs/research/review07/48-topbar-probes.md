# 聊天顶栏｜测量与放置的可复现边界

[判据和设计取舍](47-topbar.md) · R07-8，`cecc313`，应用同 `6228b71`。2027-01-01 +0800。11:46:40 原归档离线禁构建缓存单 worker，89 套 963 项零错败跳、调试构建过。之后才在临时副本加下列独立 JUnit。11:53:26 同组终版，11:56:11 从本文取出 Kotlin 加 `--rerun-tasks` 强制复跑，输出逐字相同。**一项探针**，非新增业务测试。先前核对方法签名、尺寸和改用本版字号前的轮次不累计。

## 复跑

在有[构建环境](../../ENVIRONMENT.md)和缓存的仓库根执行。只向全新临时目录写入，SDK 路径按本机换。只用归档的工程和下文一段 Kotlin，**不需要**另取源码包、联网、配置站点、设备或用户资料。

```sh
set -eo pipefail
d=$(mktemp -d)
git archive cecc313 app gradle gradlew settings.gradle.kts build.gradle.kts gradle.properties | tar -xC "$d"
cd "$d"
printf '%s\n' 'sdk.dir=/root/android-sdk' > local.properties
./gradlew --offline --max-workers=1 --no-build-cache :app:testDebugUnitTest :app:assembleDebug
# 上一步的全量 XML 另存再跑筛选；后者会替换测试结果目录。
cp -r app/build/test-results/testDebugUnitTest original-results
# 把下方 Kotlin 原样写到 app/src/test/java/Bar51Test.kt；含末尾换行。
./gradlew --offline --max-workers=1 --no-build-cache :app:testDebugUnitTest --tests Bar51Test
# 核 app/build/test-results/testDebugUnitTest/TEST-Bar51Test.xml，单项零错败跳，system-out 见末尾。
```

## 测了什么

- [应用接线](../../../app/src/main/java/ai/roleplay/ui/chat/ChatScreen.kt#L1583-L1614)按源重组槽位。**实际调用**该工程 Android 依赖中的 Material3 顶栏测量策略、Foundation 两个 Row 的测量策略及其 `placeChildren()`，以及内边距、宽度、尺寸的布局节点。`Cell` 记下各层收到的横向上限和递归放置的横坐标；`check` 是对照公式，不是把公式填进顶栏返回值。反射只为本版 JVM 试验触及内部构造器，不进产品。更新依赖可能须改名或重新核层次，不能静默换成公式通过。
- [Material3 Android 1.3.0](https://dl.google.com/dl/android/maven2/androidx/compose/material3/material3-android/1.3.0/material3-android-1.3.0-sources.jar)：`AppBar.kt:212,1893–1901,1928–1948,2138–2184,2206–2284,2538–2542`。两侧独立测量，标题只拿扣完两侧的非负余量；返回起边和动作末边各 4dp，标题两侧各 4dp。标题靠起边，动作靠末边，静止偏移 0。`TopAppBarSmallTokens:26,29` 高 64dp、TitleLarge；[应用字阶](../../../app/src/main/java/ai/roleplay/ui/theme/Theme.kt#L56-L74) 为 19sp，见同件 114–118。`IconButton:90–104`、`InteractiveComponentSize:75–104,139–142` 支持用默认 48dp 布局位，不等于图形面积或触摸边界。`Button:427,495–506,525` 的文字按钮有内距和最小宽；**按钮总宽**用 58、86、140dp 需求，通过真实 `widthIn(max=110.dp)`。不是把所有模型标签都算 110。
- [Foundation Layout Android 1.7.3](https://dl.google.com/dl/android/maven2/androidx/compose/foundation/foundation-layout-android/1.7.3/foundation-layout-android-1.7.3-sources.jar)：`Row:134–157,176–203`、`RowColumnMeasurePolicy:101–154`、`Size:104–110,802–808`。无权重项依次取剩余量，再量有权重项。锁前间隔 6，`size(15.dp)` 受父约束；`icon` 是该尺寸内部的占位叶，记录其**实收**上限。A 为当前结构；B 仅拿走模型文字按钮和 2dp；C 再给标题文字权重 1、`fill=false`；D 在 C 上把群聊的执行位移出顶栏。B～D 保留设置与更多两位，**没有模拟移出后的目的地**。
- **替身**：每个叶子声明需求宽，按传入约束夹取；没有安装窗口、跑组合、测字体字形、绘制或点击。用密度 1、从左到右、安全区后宽度，整数单位数值同 dp。叶高只是占位，基线未指定，只取横向量；没有菜单弹出、滚动、切口、手势、触摸扩展或语义树。字号用本版 `Density(1f,s)` 做 19sp 换算，分别为 19、22.6、32；**不是**把 200% 硬算成 38。每汉字按一 em，全串向上取整作压力，不是 Android `Text` 的实际字距或省略位置；两个名字同长同标称宽，本就会得到相同分配。不能由此推断人看见的字相同或 TalkBack 没有内容。
- **读数**：5 宽 × 3 按钮需求 × 3 字号 × 2 锁态 × 4 案 × 2 名 = 720 对普通/群聊分配。B～D 的按钮需求维度无效，等长名同输入，不作独立证据数。另扫 8 个文字宽度与 6 个三字样本。`[文字实际分宽, 锁分宽]` 先普通再群聊，表中只打印锁定、按钮需求 140、字号 1 的长名。位置输出为两端都含的整数区间。脚本 SHA-256 `15a6767f574dbb4c5e8a87add1e08f38ece1b9c85b60d5fa4906d49f9231be59`。

## Kotlin

```kotlin
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.layout.*
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.unit.*
import org.junit.Test

class Bar51Test : MeasureScope {
    override val density = 1f
    override val fontScale = 1f
    override val layoutDirection = LayoutDirection.Ltr
    private val rowClass = Class.forName("androidx.compose.foundation.layout.RowMeasurePolicy")
    private val barClass = Class.forName("androidx.compose.material3.AppBarKt\$TopAppBarLayout\$2\$1")
    private var base = 0
    private val slots = linkedMapOf<String, IntRange>()
    private val offered = linkedMapOf<String, Int>()

    private inner class Cell(val name: String, override val parentData: Any? = null,
                             val body: (Constraints) -> MeasureResult) : Measurable {
        override fun minIntrinsicWidth(height: Int) = error("intrinsic")
        override fun maxIntrinsicWidth(height: Int) = error("intrinsic")
        override fun minIntrinsicHeight(width: Int) = error("intrinsic")
        override fun maxIntrinsicHeight(width: Int) = error("intrinsic")
        override fun measure(constraints: Constraints): Placeable {
            offered[name] = constraints.maxWidth
            val r = body(constraints)
            return object : Placeable() {
                init {
                    measurementConstraints = constraints
                    measuredSize = IntSize(r.width, r.height)
                }
                override fun get(alignmentLine: AlignmentLine) = AlignmentLine.Unspecified
                override fun placeAt(position: IntOffset, zIndex: Float,
                                     layerBlock: (GraphicsLayerScope.() -> Unit)?) {
                    base += position.x
                    slots[name] = base until base + width
                    r.placeChildren()
                    base -= position.x
                }
            }
        }
    }
    private fun row(c: Constraints, children: List<Measurable>, end: Boolean = false): MeasureResult {
        val p = rowClass.declaredConstructors.single().newInstance(
            if (end) Arrangement.End else Arrangement.Start, Alignment.CenterVertically) as MeasurePolicy
        return with(p) { measure(children, c) }
    }
    private fun leaf(id: String, width: Int, data: Any? = null) = Cell(id, data) { c ->
        layout(c.constrainWidth(width), c.constrainHeight(48)) {}
    }
    private fun wrap(id: String, modifier: Modifier, child: Measurable, slot: Boolean = false): Cell {
        val tag = if (slot) object : LayoutIdParentData { override val layoutId = id } else null
        val node = (modifier as ModifierNodeElement<*>).create() as LayoutModifierNode
        return Cell(id, tag) { c -> with(node) { measure(child, c) } }
    }
    private val bar = barClass.declaredConstructors.single().let { ctor ->
        val t = ctor.parameterTypes.first()
        val still = java.lang.reflect.Proxy.newProxyInstance(t.classLoader, arrayOf(t)) { _, m, _ ->
            check(m.name == "offset"); 0f
        }
        ctor.isAccessible = true
        ctor.newInstance(still, Arrangement.Start, Arrangement.Center, 0) as MeasurePolicy
    }
    private val flex = Class.forName("androidx.compose.foundation.layout.RowColumnParentData").let { t ->
        t.getConstructor().newInstance().also { d ->
            t.getMethod("setWeight", Float::class.javaPrimitiveType).invoke(d, 1f)
            t.getMethod("setFill", Boolean::class.javaPrimitiveType).invoke(d, false)
        }
    }
    private fun trial(w: Int, group: Boolean, locked: Boolean, text: Int, chip: Int, plan: Char): Map<String,IntRange> {
        slots.clear(); offered.clear(); check(base == 0)
        val direct = group && plan != 'D'
        val actions = Cell("actions") { c ->
            row(c, buildList {
                if (plan == 'A') {
                    add(wrap("chip", Modifier.widthIn(max=110.dp), leaf("label",chip)))
                    add(leaf("space",2))
                }
                if (direct) add(leaf("round",48))
                add(leaf("settings",48)); add(leaf("more",48))
            }, true)
        }
        val title = Cell("row") { c ->
            row(c, buildList {
                add(leaf("text",text,if (plan in "CD") flex else null))
                if (locked) {
                    add(wrap("gap", Modifier.width(6.dp), leaf("empty",0)))
                    add(wrap("lock", Modifier.size(15.dp), leaf("icon",24)))
                }
            })
        }
        val cells = listOf(
            wrap("navigationIcon", Modifier.padding(start=4.dp), leaf("back",48), true),
            wrap("title", Modifier.padding(horizontal=4.dp), title, true),
            wrap("actionIcons", Modifier.padding(end=4.dp), actions, true)
        )
        with(bar) { measure(cells, Constraints(maxWidth=w, maxHeight=64)) }.placeChildren()
        val t = (w - 160 - (if (direct) 48 else 0) - (if (plan == 'A') minOf(chip,110)+2 else 0)).coerceAtLeast(0)
        val x = minOf(text, (t - (if (locked && plan in "CD") 21 else 0)).coerceAtLeast(0))
        check(offered["row"] == t && slots.getValue("text").count() == x)
        check(slots["back"] == 4..51 && slots["settings"] == (w-100 until w-52))
        if (locked) {
            val l = (t-x-6).coerceIn(0,15)
            check(slots.getValue("lock").count() == l && offered["icon"] == l)
        } else check("lock" !in slots)
        return slots.toMap()
    }
    @Test fun measureSlots() {
        val ems = listOf(1f,1.3f,2f).map { s ->
            val px = with(Density(1f,s)) { 19.sp.toPx() }
            println("scale=$s title=$px")
            px
        }
        fun need(n: Int, em: Float) = kotlin.math.ceil(n*em).toInt()
        val prefix = "周五读书夜北渡第二幕排练记录"
        val names = listOf(prefix+"旅客版",prefix+"渡工版")
        var pairs = 0
        for (w in listOf(300,320,360,412,600)) for (chip in listOf(58,86,140))
        for (em in ems) for (locked in listOf(false,true)) for (plan in "ABCD") {
            val outputs = names.map { name ->
                val a = trial(w,false,locked,need(name.length,em),chip,plan)
                val b = trial(w,true,locked,need(name.length,em),chip,plan)
                if (plan == 'A') check(a.getValue("chip").intersect(b.getValue("round")).size == 46)
                if (plan == 'C') check(b.getValue("round").intersect(a.getValue("settings")).isEmpty())
                if (plan == 'D') check(a == b)
                pairs++; a to b
            }
            check(outputs[0] == outputs[1])
            if (chip == 140 && em == 19f && locked) {
                fun brief(r: Map<String,IntRange>) = listOf("text","lock").map { r.getValue(it).count() }
                val (a,b) = outputs[0]
                println("$w $plan ${brief(a)} ${brief(b)}")
                if (plan == 'A' && w == 360) println("chip=${a["chip"]} round=${b["round"]}")
                if (plan == 'A' && w == 300) println("back=${b["back"]} chip=${b["chip"]}")
                if (plan == 'C' && w == 360) {
                    println("titleRow=${a["row"]} round=${b["round"]}")
                    check(a.getValue("row").intersect(b.getValue("round")).size == 44)
                }
            }
        }
        println("pairs=$pairs chars=${names[0].length}")
        for (n in listOf(19,20,25,33,34,38,40,50)) {
            val r = trial(360,true,true,n,110,'A')
            println("need=$n lock=${r.getValue("lock").count()}")
        }
        for (plan in "CD") for (em in ems) {
            val r = trial(320,true,true,need(3,em),110,plan)
            println("$plan em=$em need=${need(3,em)} text=${r.getValue("text").count()}")
        }
    }
}
```

## 输出

```text
scale=1.0 title=19.0
scale=1.3 title=22.6
scale=2.0 title=32.0
300 A [28, 0] [0, 0]
back=4..51 chip=40..149
300 B [140, 0] [92, 0]
300 C [119, 15] [71, 15]
300 D [119, 15] [119, 15]
320 A [48, 0] [0, 0]
320 B [160, 0] [112, 0]
320 C [139, 15] [91, 15]
320 D [139, 15] [139, 15]
360 A [88, 0] [40, 0]
chip=148..257 round=212..259
360 B [200, 0] [152, 0]
360 C [179, 15] [131, 15]
titleRow=56..255 round=212..259
360 D [179, 15] [179, 15]
412 A [140, 0] [92, 0]
412 B [252, 0] [204, 0]
412 C [231, 15] [183, 15]
412 D [231, 15] [231, 15]
600 A [323, 0] [280, 0]
600 B [323, 15] [323, 15]
600 C [323, 15] [323, 15]
600 D [323, 15] [323, 15]
pairs=720 chars=17
need=19 lock=15
need=20 lock=14
need=25 lock=9
need=33 lock=1
need=34 lock=0
need=38 lock=0
need=40 lock=0
need=50 lock=0
C em=19.0 need=57 text=57
C em=22.6 need=68 text=68
C em=32.0 need=96 text=91
D em=19.0 need=57 text=57
D em=22.6 need=68 text=68
D em=32.0 need=96 text=96
```
