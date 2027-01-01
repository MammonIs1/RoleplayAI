# 复现：段落里的一次出现，和取出的几个字

[决策与生产入口](54-extract.md) · `5294336`，应用 `6228b71`。使用[项目环境](../../ENVIRONMENT.md)和已缓存依赖，OpenJDK 21.0.13.1。时间均为 2027-01-01 +0800。

## 1　只在新建的隔离副本执行

16:55:46 原 89 套 963 项零错败跳及调试构建通过。第一次试跑无界面组合时因 JVM 没有实现 `android.os.Trace.beginSection` 失败；只给临时测试提供 begin/end 空桩后，16:57:44 试调通过。17:00:42 首组 9 项过，17:00:55 另进程读回试件。只收紧既有样本断言，17:04:10 从下文提取 Kotlin 在该副本加 `--rerun-tasks` 强制复跑，9 项过，`system-out` 的 12 行与首组一样，另读两件仍为 12、30 字节。次数不累计。测试只断言现象，**不计产品回归，不是修复**。

从仓库根执行。别在使用中的工程、真实资料或线上请求上运行。默认工作目录为标准 Gradle `app` 模块；不能不经核对把跟踪桩用在其它测试或性能测量中。

```sh
set -eo pipefail
p=$PWD/docs/research/review07/55-extract-probes.md
d=$(mktemp -d)
git archive 5294336 | tar -xC "$d"
cd "$d"
printf '%s\n' 'sdk.dir=/root/android-sdk' > local.properties
./gradlew --offline --no-build-cache --max-workers=1 :app:testDebugUnitTest :app:assembleDebug
cp -r app/build/test-results/testDebugUnitTest original-results
python3 - "$p" <<'PY'
import pathlib,sys
text=pathlib.Path(sys.argv[1]).read_text()
parts=text.split('`'*3+'kotlin\n')[1:]
assert len(parts)==2
for f,part in zip(('Trace','Extract56Test'),parts):
    with pathlib.Path('app/src/test/java/'+f+'.kt').open('x') as out:
        out.write(part.split('`'*3,1)[0])
PY
./gradlew --offline --no-build-cache --max-workers=1 :app:testDebugUnitTest \
    --tests ai.roleplay.ui.components.rendering.Extract56Test
python3 - <<'PY'
from pathlib import Path
import xml.etree.ElementTree as ET
x=ET.parse(next(Path('app/build/test-results/testDebugUnitTest').glob('TEST-*.Extract56Test.xml'))).getroot()
assert [int(x.get(k)) for k in ['tests','failures','errors','skipped']]==[9,0,0,0]
print(x.findtext('system-out'))
p=Path('app/build/quote56')
assert sorted(f.name for f in p.iterdir())==['draft.txt','picked.txt']
for name,expected in [('picked','八点入场'),('draft','八点入场。开场待定。')]:
    data=(p/(name+'.txt')).read_bytes()
    assert data==expected.encode('utf8')
    print(name,len(data),data.decode('utf8'))
PY
```

## 2　如何解释

- `para` 在实际 Compose Runtime 中创建一次无界面组合；无布局节点，调用依赖里的 `buildMarkdownAnnotatedString`，外层照 `MarkdownParagraph` 推入基础样式再弹出。固定色与字形样式，不启用自定义 annotator。真调分段、合段、GFM、表解析及内联处理；按生产路由选择各自的函数。没有挂载整个组件、测量字形、运行手势、打开网址或接触剪贴板。`linkAt` 按同版 `MarkdownText` **给定位置以后**的查询式和实际引用处理器试查，绝非真实点击。
- `pick` 给公开的 `TextFieldValue.getSelectedText()` **指定**端点，是受控取字段的对照，不是把现有容器换成输入框，也不是报告 Android 会选出怎样的范围。`paragraphsAreNotAnUtterance` 强制指定两个对象、次序和全长，仿同版选择管理器的拼接步骤；不含选择注册和排序。`noSilentGrowth` 用本次 JDK 的 `\X` 对照，非 Android ICU 运行结果。
- `knownOccurrenceOnly` 用内存消息库和实际编辑用例让活动版本切换。测试自行向临时目录写出**两份分别核字节的试件**，不是推荐保存双份。读回不读源库；并未运行应用留稿、真实 Room、SAF、断权、备份或设备冷启。测试中的后续文字是固定输入，不由模型生成。

## 3　测试专用跟踪空桩和九项样本

```kotlin
package android.os
object Trace {
    @JvmStatic fun beginSection(name: String) {}
    @JvmStatic fun endSection() {}
}
```

```kotlin
package ai.roleplay.ui.components.rendering

import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.TextDecoration
import ai.roleplay.core.model.*
import ai.roleplay.domain.repo.*
import ai.roleplay.domain.usecase.EditMessageUseCase
import com.mikepenz.markdown.compose.LocalMarkdownColors
import com.mikepenz.markdown.compose.LocalMarkdownTypography
import com.mikepenz.markdown.model.*
import com.mikepenz.markdown.utils.*
import kotlinx.coroutines.Dispatchers
import org.intellij.markdown.MarkdownElementTypes as M
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.ast.getTextInNode
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.parser.MarkdownParser
import org.junit.Assert.*
import org.junit.Test

class Extract56Test {
    private fun segs(s: String, n: Int = 40) = FoldParser.parse(s, "m:v7", n)
    private fun ast(s: String) = MarkdownParser(GFMFlavourDescriptor()).buildMarkdownTreeFromString(s)
    private fun para(run: String, node: ASTNode = ast(run).children.single { it.type == M.PARAGRAPH }): AnnotatedString {
        val r = Recomposer(Dispatchers.Unconfined)
        val c = Composition(object : AbstractApplier<Unit>(Unit) {
            override fun onClear() {}
            override fun insertTopDown(index: Int, instance: Unit) = error("unexpected node")
            override fun insertBottomUp(index: Int, instance: Unit) = error("unexpected node")
            override fun remove(index: Int, count: Int) = error("unexpected node")
            override fun move(from: Int, to: Int, count: Int) = error("unexpected node")
        }, r)
        val t = TextStyle.Default
        val a = Color.Black
        lateinit var out: AnnotatedString
        try {
            c.setContent {
                CompositionLocalProvider(
                    LocalMarkdownColors provides DefaultMarkdownColors(a,a,a,a,a,a,a),
                    LocalMarkdownTypography provides DefaultMarkdownTypography(t,t,t,t,t,t,t,t,t,t,t,t,t,t,t),
                ) {
                    out = buildAnnotatedString {
                        pushStyle(t.toSpanStyle())
                        buildMarkdownAnnotatedString(run, node)
                        pop()
                    }
                }
            }
            return out
        } finally { c.dispose(); r.cancel() }
    }
    private val u = "https://b.invalid/"
    private fun body(s: String) = para(MarkdownRun(segs(s).also { check(it.single().kind == FoldParser.Kind.TEXT) }).text)
    private fun AnnotatedString.linkAt(i: Int) = getStringAnnotations(MARKDOWN_TAG_URL, i, i)
        .reversed().firstOrNull()?.let { ReferenceLinkHandlerImpl().find(it.item) }
    private fun pick(a: AnnotatedString, start: Int, end: Int) = TextFieldValue(a, TextRange(start, end)).getSelectedText()

    @Test fun notEvenUnique() {
        val s = "甲：八**点**入场。乙：八点入场。"
        val p = body(s)
        assertEquals("甲：八点入场。乙：八点入场。", p.text)
        val x = pick(p, 6, 2).text
        val y = pick(p, 9, 13).text
        assertEquals("八点入场", x); assertEquals(x, y)
        val only = s.indexOf(x)
        assertEquals(only, s.lastIndexOf(x)); assertEquals("乙：", s.substring(only-2,only))
        assertEquals(2, segs(s).single().rawText.count { it == '场' })
        println("unique first=2:6 second=9:13 literal=$only owner=乙")
    }

    @Test fun timeAndAddress() {
        val x = body("[八点](${u}a)")
        val y = body("[八点](${u}b)")
        assertEquals(x.text, y.text); assertEquals("八点", x.text)
        assertEquals("${u}a", pick(x,0,2).linkAt(1)); assertEquals("${u}b", y.linkAt(1))
        val a = body("~~八点~~八点半")
        val b = body("八点八点半")
        assertEquals(a.text, b.text)
        assertTrue(a.spanStyles.any { it.start==0 && it.end==2 && it.item.textDecoration == TextDecoration.LineThrough })
        assertFalse(b.spanStyles.any { it.item.textDecoration == TextDecoration.LineThrough })
        println("same label distinct URLs; strike 0:2 plain=${a.text}")
    }

    @Test fun wordsAfterLink() {
        for (s in listOf("<$u> 后文", "$u 后文", "[站点]($u) 后文", "站点 后文")) {
            val a = body(s)
            val i = a.text.indexOf('文'); check(i>0)
            val spans = a.getStringAnnotations(MARKDOWN_TAG_URL,0,a.length)
            println("url $s -> ${a.text} @${i}=${a.linkAt(i)} ranges=${spans.map { it.start to it.end }}")
            if (s.startsWith('<') || s.startsWith(u)) {
                assertEquals(u + " 后文", a.text); assertTrue(i > u.length)
                assertEquals(u, a.linkAt(i)); assertEquals(u, pick(a,i-1,i+1).linkAt(1))
                assertEquals(0,spans.single().start); assertEquals(a.length, spans.single().end)
            }
            if (s.startsWith('[')) { assertEquals(u, a.linkAt(1)); assertNull(a.linkAt(i)) }
            if (s.startsWith('站')) assertNull(a.linkAt(i))
        }
    }

    @Test fun pictureBetweenDigits() {
        val s = "第2![座](${u}p)0页"
        val nodes = ast(s).children
        assertEquals(M.PARAGRAPH, nodes.single().type)
        assertTrue(nodes.single().children.any { it.type == M.IMAGE })
        val a = body(s)
        val image = a.getStringAnnotations(0,a.length).single { it.item == MARKDOWN_TAG_IMAGE_URL }
        assertEquals("${u}p", pick(a,image.start,image.end).text)
        val r = "第2![座][图]0页\n\n[图]: ${u}p"
        val run = MarkdownRun(segs(r).also { assertEquals(FoldParser.Kind.TEXT,it.single().kind) }).text
        assertEquals(r,run)
        val tree = ast(run)
        val first = tree.children.single { it.type == M.PARAGRAPH }
        assertTrue(first.children.any { it.type == M.IMAGE }); assertTrue(tree.children.any { it.type == M.LINK_DEFINITION })
        val ref = para(run,first)
        println("image=${a.text} range=${image.start}:${image.end} reference=${ref.text} direct=${body("第20页").text}")
        assertEquals("第20页",ref.text); assertEquals(body("第20页").text, ref.text)
        assertFalse(r.contains("第20页"))
    }

    @Test fun paragraphsAreNotAnUtterance() {
        val s = "第2\n\n0页"
        val m = MarkdownRun(segs(s)).text
        val p = ast(m).children.filter { it.type == M.PARAGRAPH }.map { para(m,it) }
        assertEquals(2, p.size)
        val joined = buildAnnotatedString { p.forEach { append(it.subSequence(0,it.length)) } }
        assertEquals("第20页", joined.text)
        assertFalse(s.contains(joined.text)); println("forced join ${p.map { it.text }} -> ${joined.text}")
    }

    @Test fun codeAndCells() {
        val raw = "今晚`八点`入场"
        val m = body(raw)
        val s = "| 正门 | 侧门 |\r\n| - | - |\r\n| $raw | 今晚[八点]($u)入场 | 不入表 |"
        val seg = segs(s).single()
        val t = (seg.table as TableBlock.Ready).table
        val row = t.rows.single().map { InlineSpans.build(it,Color.Blue) }
        assertEquals(2, row.size); assertEquals(row[0].text,row[1].text)
        assertEquals("今晚八点入场",row[0].text); assertEquals("今晚 八点 入场",m.text)
        assertNull(row[1].linkAt(3)); assertEquals(s,seg.rawText)
        assertTrue(seg.rawText.contains("不入表")); assertFalse(t.rows.flatten().contains("不入表"))
        println("paragraph=${m.text} cells=${row.map { it.text }} source has extra cell")
    }

    @Test fun whereOffsetsMove() {
        val s = "甲\r\n乙\r\n丙\r\n~~~txt\r\n八点入场\r\n批注\r\n~~~\r\n后段"
        val lf = s.replace("\r\n","\n")
        val x = segs(s,2); val y = segs(s,1)
        assertEquals(3,x.size); assertFalse(x[1].autoCollapse); assertTrue(y[1].autoCollapse)
        assertEquals(listOf("八点入场"), y[1].previewLines)
        assertTrue(y[1].rawText.contains("批注")); assertFalse(y[1].rawText.contains('\r'))
        val whole = MarkdownRun(x)
        assertEquals(whole.text,MarkdownRun(segs(lf,2)).text)
        val separate = MarkdownRun(listOf(y[1]))
        val a = ast(whole.text).children.single { it.type == M.CODE_FENCE }
        val b = ast(separate.text).children.single { it.type == M.CODE_FENCE }
        assertNotEquals(a.startOffset,b.startOffset)
        assertEquals(whole.codeKeyAt(a.startOffset), separate.codeKeyAt(b.startOffset))
        assertNull(whole.codeKeyAt(a.startOffset-1))
        assertEquals(a.getTextInNode(whole.text).toString(), b.getTextInNode(separate.text).toString())
        val starts = listOf(s,lf,whole.text,separate.text).map { it.indexOf("八点") }
        assertEquals(4,starts.distinct().size)
        println("source CRLF/LF/run/expanded=$starts; fence=${a.startOffset}/${b.startOffset}; preview=${y[1].previewLines}")
    }

    @Test fun noSilentGrowth() {
        val s = "🚉e\u0301👩‍🔬八点入场"
        val p = body(s)
        assertEquals(s,p.text)
        val edge = Regex("\\X").findAll(s).map { it.range.first }.toList()+s.length
        assertEquals(listOf(0,2,4,9,10,11,12,13),edge)
        for (i in listOf(1,3,6)) {
            assertFalse(i in edge)
            assertEquals(i,pick(p,0,i).length)
        }
        assertEquals(6,s.codePointCount(0,9))
        println("edges=$edge start utf16=9 scalar=${s.codePointCount(0,9)} clusters=${edge.indexOf(9)}")
    }

    @Test fun knownOccurrenceOnly() {
        val s = "上周：八点入场。\n\n本周：八点入场。"
        val st = InMemoryMessageStore().apply {
            createConversation(ConversationRow("c","例",ConversationMode.CHAT,"A"))
            createBranch(BranchRow("A","c","主线",null,null,true))
            createMessage(MessageRow("m","c",null,SpeakerType.AGENT))
            createVersion(MessageVersionRow("v7","m",s,VersionSource.AI_GENERATION,null))
            appendToBranch("A","m","v7")
        }
        val run = MarkdownRun(segs(s)).text; assertEquals(s,run)
        val n = ast(run).children.filter { it.type == M.PARAGRAPH }[1]
        val p = para(run,n); assertEquals(n.getTextInNode(s).toString(),p.text)
        val word = pick(p,7,3).text
        val i = n.startOffset+3
        assertEquals("八点入场",word); assertEquals(word, s.substring(i,i+4)); assertNotEquals(i,s.indexOf(word))
        val edit = EditMessageUseCase(st) { "v8" }.saveEdit("c","m",s.replace("本周", "已废"))
        assertEquals("v7",edit.parentVersionId); assertEquals(s, st.getVersion("v7")!!.content)
        val active = st.branchMessagesWithContent("A").single().content!!
        assertNotEquals(s,active); assertEquals(word,active.substring(i,i+4))
        val draft = word + "。开场待定。"
        val dir = java.io.File("build/quote56").apply { mkdirs() }
        java.io.File(dir,"picked.txt").writeText(word)
        java.io.File(dir,"draft.txt").writeText(draft)
        println("v7/v8 @${i}:${i+4} same slice, owner changed; plain=$word, draft=$draft")
    }
}
```
