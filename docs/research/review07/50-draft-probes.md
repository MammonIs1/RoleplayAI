# 草稿与发言｜列、行与本地发送拦截的复跑方法

[R07-9 的判断和替案](49-draft.md) · 冻结 `35eefb4`（应用同 `6228b71`）。2027-01-01 +0800，12:09:26 隔离归档 Gradle 离线、禁构建缓存、单 worker，原 89 套 963 测零错败跳、调试构建过。12:13:45 首组通过，12:16:01 加入合并提示和停止专位对照，终版两项均过。14:02:01 从本文提取 Kotlin 加 `--rerun-tasks` 强制复跑，两项通过、38 行输出逐字相同。不累加，不计入产品测试。没有调用服务、执行搜索、读写真实资料、装机或触屏。

## 复跑

有[本项目构建环境](../../ENVIRONMENT.md)和依赖缓存的仓库根下，使用全新临时目录。以下脚本从本文提取测试，SDK 路径按本机替换。结果看最后一个 XML 的两个测试和末尾 `system-out`，不是用输出当输入。

```sh
set -eo pipefail
p=$PWD/docs/research/review07/50-draft-probes.md
d=$(mktemp -d)
git archive 35eefb4 | tar -xC "$d"
cd "$d"
printf '%s\n' 'sdk.dir=/root/android-sdk' > local.properties
./gradlew --offline --max-workers=1 --no-build-cache :app:testDebugUnitTest :app:assembleDebug
cp -r app/build/test-results/testDebugUnitTest original-results
python3 - "$p" <<'PY'
import pathlib,sys
src=pathlib.Path(sys.argv[1]).read_text().split('`'*3+'kotlin\n',1)[1].split('`'*3,1)[0]
pathlib.Path('app/src/test/java/Dock52Test.kt').write_text(src)
PY
./gradlew --offline --max-workers=1 --no-build-cache :app:testDebugUnitTest --tests Dock52Test
# app/build/test-results/testDebugUnitTest/TEST-Dock52Test.xml
```

## 实测与假设的分界

- `blocked`：用合成 `ConversationRow` 和 `SearchSlot.stage`，故意越过 UI 检查，实际调用 [SearchSlot.acceptNew / storeNewMessage](../../../app/src/main/java/ai/roleplay/ui/chat/TurnSearch.kt#L15-L58)、[本地回执与分派](../../../app/src/main/java/ai/roleplay/ui/chat/ChatTurn.kt#L30-L62)。`append` 只计会否进入写入回调，`ack` 只计回执；`kept` 比对象身份，不按文本比。普通模式有模型标识、不绑定，无真实持久化或请求。**没调用角色轮，也没检验取消或选区恢复。**
- `compare`：按 [ChatScreen](../../../app/src/main/java/ai/roleplay/ui/chat/ChatScreen.kt#L1614-L1656) 和 [输入区](../../../app/src/main/java/ai/roleplay/ui/chat/ChatScreen.kt#L1788-L1852)重组测量树，沿用[上一组](48-topbar-probes.md)的 JVM 宿主办法。调本工程的 Android Foundation Layout 1.7.3 `ColumnMeasurePolicy`、`RowMeasurePolicy`、`Modifier.padding`、`Modifier.size` 节点和真实 `placeChildren()`。`RowColumnParentData` 反射只用于这一版测试。纵向无权重项依次拿余量，再给权重项；输入横行的权重只分宽，不能从上面的提示行要回高度。对照公式只在测量后断言；输出的三元组都读取放置位。`history` 是与现版同权重的占位叶，不是 LazyColumn 的内部项或滚动模拟。无组合、Surface 效果、字形、触控扩展、IME 动画与语义树。
- 宽 360，密度 1，从左到右，数值等同 dp。`h` 是**已**扣去顶栏、系统及键盘占用后，给内部 Column 的实剩高度，不由机型、键盘比例或重复扣 inset 推导。`staged` 指群聊有待用手动资料，`find` 指消息查找条打开，`n` 是输入区所需显示行数，不自动推算换行。用 [RSpacing](../../../app/src/main/java/ai/roleplay/ui/theme/DesignTokens.kt#L65-L75) 实值，按[应用字阶](../../../app/src/main/java/ai/roleplay/ui/theme/Theme.kt#L56-L74)的 15、21、24sp 行距，用 `Density(1f,s)` 换算再逐行取整。字号倍率 2 得 27、35、36，**不等于实际 Android 行框高度**。输入和查找框用 `32 + 行数 × 24sp换算值`；小字提示普通两行、大字四行是压力输入，不是实排。图标和文字按钮取 48 高，现版末位按显式 44。资料操作宽各假定 58，查找计数宽假定 30；省略查找行的横向间距、框线与其它不参与该纵向分配的包装，不推算水平可用性。没有撤销、回底、两种错误。
- O 现版次序。C 顶栏专位、P 去向外再常驻一行、D 从去向开独立核对；三案先同价给去向 48，P 再占 48，末位均 48。C、P、D 是**编辑时**对照，不含额外运行控件；C 与 D 同高是结构相同，不是两份独立胜证。`review` 另排：上、下各 48，其间给核对内容，最低示例四行 21sp 加 16。**不是完整名单**。K 把去向和阻断写成同一可查处，留 48 停止位和 48 空位，只把查看与移开资料的具体操作后置；假定合写两行或四行加 8、至少 48 高。用三种显示行数做对照，而非实际折起输入框。坐标只验这一宽、这一方向的布局位。
- O/C/P/D 用 11 个高度、2 字号、3 行数、2 种资料状态、2 种查找状态，逐格断言，只印子集。每格 `[列表高, 输入框高, 末位高]`，依次 O、C、P、D。K 的每行依次显示 1、2、4 行；另列小窗。范围两端含，`64..63` 是空。`zero text` 令文字和两个输入框的需求高均为 0，按钮、边距照旧，用来排除“只要把字缩小即可”，不是产品外观。Kotlin SHA-256 `f7f851e6b29f253a5bc929e68c9db258f585fd5379ce9163a63efa5abad5ab3c`。

## Kotlin

```kotlin
import ai.roleplay.core.model.ConversationMode
import ai.roleplay.domain.generation.GenerationContext
import ai.roleplay.domain.repo.ConversationRow
import ai.roleplay.ui.chat.*
import ai.roleplay.ui.theme.RSpacing
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.layout.*
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.unit.*
import kotlinx.coroutines.runBlocking
import org.junit.Test

class Dock52Test : MeasureScope {
    override val density = 1f
    override val fontScale = 1f
    override val layoutDirection = LayoutDirection.Ltr
    private fun policy(name: String, a: Any, b: Any) = Class.forName(
        "androidx.compose.foundation.layout.${name}MeasurePolicy"
    ).declaredConstructors.single().newInstance(a,b) as MeasurePolicy
    private val col = policy("Column", Arrangement.Top, Alignment.Start)
    private val row = policy("Row", Arrangement.Start, Alignment.CenterVertically)
    private val spaced = policy("Row", Arrangement.spacedBy(RSpacing.x2), Alignment.CenterVertically)
    private val flex = Class.forName("androidx.compose.foundation.layout.RowColumnParentData").let { t ->
        t.getConstructor().newInstance().also {
            t.getMethod("setWeight", Float::class.javaPrimitiveType).invoke(it,1f)
            t.getMethod("setFill", Boolean::class.javaPrimitiveType).invoke(it,true)
        }
    }
    private var x = 0
    private var y = 0
    private val horiz = linkedMapOf<String,IntRange>()
    private val slots = linkedMapOf<String,IntRange>()
    private inner class Cell(val key: String, override val parentData: Any? = null,
                             val body: (Constraints) -> MeasureResult) : Measurable {
        override fun minIntrinsicWidth(height: Int) = error("intrinsic")
        override fun maxIntrinsicWidth(height: Int) = error("intrinsic")
        override fun minIntrinsicHeight(width: Int) = error("intrinsic")
        override fun maxIntrinsicHeight(width: Int) = error("intrinsic")
        override fun measure(constraints: Constraints): Placeable {
            val r = body(constraints)
            return object : Placeable() {
                init { measurementConstraints = constraints; measuredSize = IntSize(r.width,r.height) }
                override fun get(alignmentLine: AlignmentLine) = AlignmentLine.Unspecified
                override fun placeAt(position: IntOffset, zIndex: Float,
                                     layerBlock: (GraphicsLayerScope.() -> Unit)?) {
                    x += position.x; y += position.y
                    horiz[key] = x until x+width
                    check(slots.put(key, y until y+height) == null)
                    r.placeChildren()
                    x -= position.x; y -= position.y
                }
            }
        }
    }
    private fun leaf(key: String, h: Int, w: Int = 360, data: Any? = null) = Cell(key,data) { c ->
        layout(c.constrainWidth(w), c.constrainHeight(h)) {}
    }
    private fun wrap(key: String, m: Modifier, child: Measurable): Cell {
        val node = (m as ModifierNodeElement<*>).create() as LayoutModifierNode
        return Cell(key) { c -> with(node) { measure(child,c) } }
    }
    private fun line(key: String, p: MeasurePolicy, vararg children: Measurable) = Cell(key) { c ->
        with(p) { measure(children.toList(), c) }
    }
    private fun place(h: Int, children: List<Measurable>) {
        slots.clear(); horiz.clear(); check(y == 0 && x == 0)
        with(col) { measure(children, Constraints.fixed(360,h)) }.placeChildren()
    }
    private fun span(name: String) = slots.getValue(name).count()
    private fun lh(s: Float,n: Int) = with(Density(1f,s)) { n.sp.roundToPx() }
    private fun page(h: Int, plan: Char, n: Int, staged: Boolean, find: Boolean,
                     s: Float, zero: Boolean = false): List<Int> {
        val label = if (zero) 0 else lh(s,15)
        val field = if (zero) 0 else 32+n*lh(s,24)
        val one = if (zero) 0 else 32+lh(s,24)
        val pad = RSpacing.screenH
        val a = RSpacing.x1; val b = RSpacing.x2
        val note = if (s == 1f) label*2 else label*4
        val compact = maxOf(48, (if (staged) note else label)+8)
        val dock = buildList<Measurable> {
            if (plan == 'O') add(wrap("route",Modifier.padding(top=b),leaf("name",label)))
            else if (plan == 'K') add(wrap("route",Modifier.padding(horizontal=pad),
                line("check",spaced,leaf("cue",compact,0,flex),leaf("stop",48,48),leaf("empty",0,48))))
            else add(leaf("route",48))
            if (plan == 'P') add(leaf("round",48))
            if (staged && plan!='K') add(wrap("block",Modifier.padding(start=pad,end=pad,top=a),
                line("info",row,leaf("glass",14,14),leaf("gap",0,4),leaf("reason",note,0,flex),
                    leaf("view",48,58),leaf("clear",48,58))))
            add(wrap("entry",Modifier.padding(start=pad,end=pad,top=a,bottom=b),
                line("keys",spaced,leaf("web",48,48),leaf("input",field,0,flex),
                    wrap("end",Modifier.size(if (plan=='O') 44.dp else 48.dp),leaf("icon",24,24)))))
        }
        place(h,buildList {
            if (find) add(wrap("find",Modifier.padding(horizontal=pad,vertical=a),
                line("lookup",row,leaf("query",one,0,flex),leaf("count",label,30),
                    leaf("up",48,48),leaf("down",48,48),leaf("close",48,48))))
            add(leaf("history",0,0,flex))
            add(line("dock",col,*dock.toTypedArray()))
        })
        val above = if (find) maxOf(one,48)+8 else 0
        val before = above + if (plan=='K') compact else
            (if (plan=='O') label+8 else if (plan=='P') 96 else 48) +
            (if (staged) maxOf(48,note)+4 else 0)
        val inner = (h-before-12).coerceAtLeast(0)
        val body = (inner-maxOf(48,field)).coerceAtLeast(0)
        val end = if (plan == 'O') 44 else 48
        check(span("history")==body && span("input")==minOf(field,inner) && span("end")==minOf(end,inner))
        check(slots.getValue("history").first == (slots["find"]?.count() ?: 0))
        if (plan=='K') {
            check(horiz["cue"]==16..231 && horiz["stop"]==240..287 && horiz["end"]==296..343)
            check(span("stop")== (h-above).coerceIn(0,48))
        }
        return listOf(span("history"),span("input"),span("end"))
    }
    @Test fun compare() {
        for (s in listOf(1f,2f)) {
            println("s=$s line="+listOf(15,21,24).map { lh(s,it) })
            for (n in listOf(1,2,4)) for (staged in listOf(false,true)) for (find in listOf(false,true)) {
                for (h in listOf(128,150,180,200,232,240,264,280,304,400,560)) {
                    val r = "OCPD".map { page(h,it,n,staged,find,s) }
                    check(r[1]==r[3])
                    if ((s==1f && !find && (h==240 || n==4 && staged && h in listOf(280,304))) ||
                        (s==1f && n==4 && staged && find && h in listOf(150,180,240)) ||
                        (s==2f && staged && !find && n!=2 && h in listOf(240,400,560)))
                        println("h=$h n=$n staged=$staged find=$find $r")
                }
            }
            for (h in listOf(180,240,400)) {
                place(h,listOf(leaf("return",48),leaf("decision",0,0,flex),leaf("commit",48)))
                val needed = lh(s,21)*4+16
                println("review $h have=${span("decision")} need=$needed")
            }
            for (h in listOf(240,400)) {
                println("K $h staged "+listOf(1,2,4).map { page(h,'K',it,true,false,s) })
            }
        }
        for (h in listOf(128,129)) println("zero text $h "+page(h,'O',4,true,true,1f,true))
        page(150,'O',4,true,true,1f)
        println(listOf("find","history","route","block","entry","input","end").associateWith { slots[it] })
        for (h in listOf(96,150)) {
            val v = page(h,'K',4,true,true,1f)
            println("K $h find staged $v stop=${span("stop")}")
        }
        println(listOf("cue","stop","end").associateWith { horiz[it] })
    }
    @Test fun blocked() = runBlocking {
        for (mode in listOf(ConversationMode.GROUP, ConversationMode.ARENA, ConversationMode.CHAT)) {
            val ctx = GenerationContext(ConversationRow("id","t",mode,"line",modelConfigId="m"))
            val pending = SearchSlot().apply { stage("paper") }
            val src = pending.pending.value!!
            var append = 0; var ack = 0
            val rejected = try {
                pending.acceptNew({ ack++ }) { p -> storeNewMessage(ctx,p) { append++; "v1" } }
                false
            } catch (_: LocalSendFailure) { true }
            val kept = pending.pending.value === src
            val group = routeGeneration(ctx) { error("no binding") } == GenerationRoute.Group
            check(rejected==group && kept==group && append==ack && ack==if (group) 0 else 1)
            println("$mode append=$append ack=$ack kept=$kept")
        }
    }
}
```

## 输出

```text
GROUP append=0 ack=0 kept=true
ARENA append=0 ack=0 kept=true
CHAT append=1 ack=1 kept=false
s=1.0 line=[15, 21, 24]
h=240 n=1 staged=false find=false [[149, 56, 44], [124, 56, 48], [76, 56, 48], [124, 56, 48]]
h=240 n=1 staged=true find=false [[97, 56, 44], [72, 56, 48], [24, 56, 48], [72, 56, 48]]
h=240 n=2 staged=false find=false [[125, 80, 44], [100, 80, 48], [52, 80, 48], [100, 80, 48]]
h=240 n=2 staged=true find=false [[73, 80, 44], [48, 80, 48], [0, 80, 48], [48, 80, 48]]
h=240 n=4 staged=false find=false [[77, 128, 44], [52, 128, 48], [4, 128, 48], [52, 128, 48]]
h=240 n=4 staged=true find=false [[25, 128, 44], [0, 128, 48], [0, 80, 48], [0, 128, 48]]
h=280 n=4 staged=true find=false [[65, 128, 44], [40, 128, 48], [0, 120, 48], [40, 128, 48]]
h=304 n=4 staged=true find=false [[89, 128, 44], [64, 128, 48], [16, 128, 48], [64, 128, 48]]
h=150 n=4 staged=true find=true [[0, 0, 0], [0, 0, 0], [0, 0, 0], [0, 0, 0]]
h=180 n=4 staged=true find=true [[0, 29, 29], [0, 4, 4], [0, 0, 0], [0, 4, 4]]
h=240 n=4 staged=true find=true [[0, 89, 44], [0, 64, 48], [0, 16, 16], [0, 64, 48]]
review 180 have=84 need=100
review 240 have=144 need=100
review 400 have=304 need=100
K 240 staged [[124, 56, 48], [100, 80, 48], [52, 128, 48]]
K 400 staged [[284, 56, 48], [260, 80, 48], [212, 128, 48]]
s=2.0 line=[27, 35, 36]
h=240 n=1 staged=true find=false [[13, 68, 44], [0, 68, 48], [0, 20, 20], [0, 68, 48]]
h=400 n=1 staged=true find=false [[173, 68, 44], [160, 68, 48], [112, 68, 48], [160, 68, 48]]
h=560 n=1 staged=true find=false [[333, 68, 44], [320, 68, 48], [272, 68, 48], [320, 68, 48]]
h=240 n=4 staged=true find=false [[0, 81, 44], [0, 68, 48], [0, 20, 20], [0, 68, 48]]
h=400 n=4 staged=true find=false [[65, 176, 44], [52, 176, 48], [4, 176, 48], [52, 176, 48]]
h=560 n=4 staged=true find=false [[225, 176, 44], [212, 176, 48], [164, 176, 48], [212, 176, 48]]
review 180 have=84 need=156
review 240 have=144 need=156
review 400 have=304 need=156
K 240 staged [[44, 68, 48], [8, 104, 48], [0, 112, 48]]
K 400 staged [[204, 68, 48], [168, 104, 48], [96, 176, 48]]
zero text 128 [0, 0, 0]
zero text 129 [0, 0, 1]
{find=0..63, history=64..63, route=64..86, block=87..138, entry=139..149, input=143..142, end=143..142}
K 96 find staged [0, 0, 0] stop=32
K 150 find staged [0, 26, 26] stop=48
{cue=16..231, stop=240..287, end=296..343}
```
