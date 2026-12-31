# 研究附录：代码保真、图表、编辑与 Markdown 一次分享的复现样本

[12 分析与范围](12-route.md)。只用虚构消息。**断言现象存在以固定反例，不是修复、不是用户事故，也不是新增项目用例。** 以下在 `23ded5d` 的全新临时 `git archive` 中运行，`app` 同 `6228b71`。副本中自行写入本地 `local.properties` 的 `sdk.dir`，不要复制用户配置。先执行基线：

```sh
./gradlew --offline --no-build-cache :app:testDebugUnitTest :app:assembleDebug
```

## 1　JVM

将以下唯一 Kotlin 块另存到**临时副本** `app/src/test/java/ai/roleplay/ui/components/rendering/Review07FidelityTest.kt`，运行：

```sh
./gradlew --offline --no-build-cache :app:testDebugUnitTest \
  --tests 'ai.roleplay.ui.components.rendering.Review07FidelityTest'
```

使用真实分段、MarkdownRun、JetBrains GFM 解析器、图表及文件解析、单会话分享构造器、内存 Store 和编辑用例。`card()` 仅等价摘取当前 Compose 函数内的纯文本表达式，非直接调用 UI；依赖版本或提取规则改变后须回源码复核。此测试不跑高亮、布局、文件写入、真实模型和 Android。

~~~~~kotlin
package ai.roleplay.ui.components.rendering

import ai.roleplay.domain.export.ConversationExporter
import ai.roleplay.domain.repo.BranchMessageFullRow
import ai.roleplay.core.model.ConversationMode
import ai.roleplay.core.model.SpeakerType
import ai.roleplay.core.model.VersionSource
import ai.roleplay.domain.repo.BranchRow
import ai.roleplay.domain.repo.ConversationRow
import ai.roleplay.domain.repo.InMemoryMessageStore
import ai.roleplay.domain.repo.MessageRow
import ai.roleplay.domain.repo.MessageVersionRow
import ai.roleplay.domain.usecase.EditMessageUseCase
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.MarkdownTokenTypes
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.ast.findChildOfType
import org.intellij.markdown.ast.getTextInNode
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.parser.MarkdownParser
import org.junit.Assert.*
import org.junit.Test

class Review07FidelityTest {
    private fun segs(source: String) = FoldParser.parse(source, "r07", 40)
    private fun fences(source: String): List<ASTNode> {
        val tree = MarkdownParser(GFMFlavourDescriptor()).buildMarkdownTreeFromString(source)
        fun visit(n: ASTNode): List<ASTNode> = if (n.type == MarkdownElementTypes.CODE_FENCE) listOf(n)
            else n.children.flatMap(::visit)
        return visit(tree)
    }
    // Equivalent of RichMarkdown:133–152 for a CODE_FENCE, not a Compose call.
    private fun card(source: String): Pair<String?,String> {
        val md = MarkdownRun(segs(source)).text
        val n = fences(md).single()
        val info = n.findChildOfType(MarkdownTokenTypes.FENCE_LANG)?.getTextInNode(md)?.toString()
        val ls = n.getTextInNode(md).toString().lines()
        val code = if (ls.size >= 2) ls.drop(1).dropLast(1).joinToString("\n") else ""
        return info to code
    }
    @Test fun lastLine() {
        assertEquals("python" to "答=2", card("```python\n答=2\n```"))
        assertEquals("python" to "", card("```python\n答=2"))
        assertEquals("a=1", card("~~~python\na=1\nb=2").second)
        assertEquals("a=1\nb=2",card("~~~python\na=1\nb=2\n").second)
        assertEquals("a=1\nb=2",card("~~~python\na=1\nb=2\n~~~~").second)
    }
    @Test fun infoAndLineEndings() {
        val s = "```python demo.py\r\na=1\r\nb=2\r\n```"
        assertEquals("python demo.py" to "a=1\nb=2", card(s))
        val f = segs(s).single()
        assertTrue(f.title.contains("python"))
        assertFalse(f.rawText.contains('\r'))
        assertEquals("a=1\n", card("```python\na=1\n\n```").second)
    }
    @Test fun thresholdAndPreview() {
        val open = "```python\n" + (1..41).joinToString("\n") { "x=$it" }
        val u = segs(open).single()
        assertFalse(u.autoCollapse)
        assertTrue(u.title.contains("未闭合"))
        assertEquals("x=40",card(open).second.lines().last())
        val closed = segs("$open\n```").single()
        assertTrue(closed.autoCollapse)
        assertTrue(closed.rawText.endsWith("x=41\n```"))
        assertEquals("x=41",card(closed.rawText).second.lines().last())
    }
    @Test fun twoFencesWithProse() {
        val md = "说明\n```js\nA\n```\n另一段\n```js\nB\n```"
        val run = MarkdownRun(segs(md))
        assertEquals(md.replace("\n```js", "\n\n```js").replace("```\n另一段", "```\n\n另一段"), run.text)
        val codes = fences(run.text)
        assertEquals(2,codes.size)
        assertNotNull(run.codeKeyAt(codes.first().startOffset))
        assertNotEquals(run.codeKeyAt(codes.first().startOffset),run.codeKeyAt(codes.last().startOffset))
    }
    @Test fun conversationalMarkdown() {
        fun exported(first: String): String {
            val a = BranchMessageFullRow(1,"m1","v1","AGENT",null,first,null,null,1)
            val b = a.copy(position=2,messageId="m2",versionId="v2",speakerType="USER",content="另一个问题")
            return ConversationExporter.buildMarkdown("例",listOf(a,b),{null},1L)
        }
        val open = "```js\nconst day = 5"
        val md = exported(open)
        assertTrue(md.contains(open))
        assertTrue(fences(md).single().getTextInNode(md).contains("**用户**\n\n另一个问题"))
        val closed = exported(open+"\n```")
        assertFalse(fences(closed).single().getTextInNode(closed).contains("另一个问题"))
    }
    @Test fun fileAndChart() {
        val f = segs("```file\n{\"name\":\"节目单.pdf\"}\n备注：新版本明天发").single()
        assertEquals(FoldParser.Kind.FILE, f.kind)
        assertTrue(f.rawText.endsWith("新版本明天发"))
        assertEquals("节目单.pdf",parseFileSpec(f.rawText)?.name)
        assertNull(parseFileSpec(f.rawText)?.uri)
        val s = "```chart\n{\"type\":\"line\",\"series\":[{\"values\":[2,4]}]}\n注：两组人数"
        val c = segs(s).single()
        assertEquals(FoldParser.Kind.CHART,c.kind)
        assertEquals(listOf(2f,4f),parseChartSpec(c.rawText)?.series?.single()?.values)
        assertEquals(FoldParser.Kind.FENCE,segs(s.replace("chart", "chart demo")).single().kind)
    }
    @Test fun unsupportedColumnType() {
        val raw="""{"type":"radar","series":[{"values":[1,2]}]}"""
        assertEquals("radar",parseChartSpec(raw)?.type)
        assertEquals(false,parseChartSpec(raw)?.horizontal)
        assertEquals("bar",parseChartSpec(raw.replace("radar", "bar"))?.type)
    }
    @Test fun literalWebSources() {
        for (tag in listOf("html", "svg", "css", "javascript", "webgl", "latex", "mermaid")) {
            val source = "```$tag\n示例\n```"
            assertEquals(FoldParser.Kind.FENCE,segs(source).single().kind)
            assertEquals(tag to "示例",card(source))
        }
    }
    @Test fun rowProtocolAndComponentAreNotEquivalent() {
        val raw = """{"chartType":"line","xKey":"month","series":[{"dataKey":"n"}],"data":[{"month":"May","n":2}]}"""
        val good = segs("```chart\n$raw\n```").single()
        assertEquals(FoldParser.Kind.CHART,good.kind)
        assertEquals(listOf(2f),parseChartSpec(good.rawText)?.series?.single()?.values)
        assertNull(parseChartSpec(raw.replace("line", "radar")))
        assertEquals(FoldParser.Kind.TEXT,segs("<Chart content={$raw}/>").single().kind)
        assertEquals(FoldParser.Kind.TEXT,segs("<CodeBlock language=\"js\">A</CodeBlock>").single().kind)
        assertEquals(FoldParser.Kind.TEXT,segs("<WritingBlock>邀请</WritingBlock>").single().kind)
    }
    @Test fun finiteNumbersAndCategoryCount() {
        val raw = """{"type":"bar","categories":["甲"],"series":[{"values":[1,2,1e40]}]}"""
        val v = checkNotNull(parseChartSpec(raw))
        assertEquals(1,v.categories.size)
        assertEquals(3,v.series.single().values.size)
        assertEquals(false,v.series.single().values.last()?.isFinite())
    }
    private fun story() = InMemoryMessageStore().apply {
        createConversation(ConversationRow("c","试稿",ConversationMode.CHAT,"A"))
        createBranch(BranchRow("A","c","主线",null,null,true))
        createBranch(BranchRow("B","c","支线","A",null,false))
        createMessage(MessageRow("m","c",null,SpeakerType.AGENT))
        createVersion(MessageVersionRow("a","m","原稿",VersionSource.AI_GENERATION,null))
        appendToBranch("A","m","a")
    }
    @Test fun lateEditUsesBranchAtSave() {
        val store=story()
        store.createVersion(MessageVersionRow("b","m","已改",VersionSource.USER_EDIT,"a"))
        store.appendToBranch("B","m","b")
        val viewed=store.branchMessagesWithContent("A").single().content!!
        store.setActiveBranch("c","B")
        val edit=EditMessageUseCase(store).saveEdit("c","m",viewed+"！")
        assertEquals("b",edit.parentVersionId)
        assertEquals("原稿",store.branchMessagesWithContent("A").single().content)
        assertEquals("原稿！",store.branchMessagesWithContent("B").single().content)
        assertEquals("已改",store.getVersion("b")?.content)
    }
    @Test fun noPinTarget() {
        val store=story()
        store.setActiveBranch("c","B")
        val res=runCatching { EditMessageUseCase(store).saveEdit("c","m","修改") }
        assertTrue(res.exceptionOrNull() is IllegalArgumentException)
        assertEquals("修改",store.versionsOf("m").single { it.id != "a" }.content)
        assertTrue(store.branchMessages("B").isEmpty())
        assertEquals("a",store.branchMessages("A").single().versionId)
    }
}
~~~~~

## 2　SQLite

在同一临时副本根目录保存下列 Python，执行 `python3 rows.py`。使用该副本生成的 Room v14 表与索引定义，要求两条关键写语句与 KSP 生成文件一致。`isolation_level=None` 让每个单独语句各自提交，模拟普通「保存」路径两个 DAO 各自的事务边界，不模拟并发调度、Room 运行时或「保存并重发」的外层事务。

```python
import json, sqlite3
from pathlib import Path

schema = Path('app/schemas/ai.roleplay.data.db.AppDatabase/14.json')
entities = json.loads(schema.read_text())['database']['entities']
insert = 'INSERT OR REPLACE INTO `message_versions` (`id`,`messageId`,`content`,`contentType`,`metadataJson`,`source`,`parentVersionId`,`modelConfigId`,`paramsJson`,`createdAt`) VALUES (?,?,?,?,?,?,?,?,?,?)'
pin = 'UPDATE branch_messages SET versionId = ? WHERE branchId = ? AND messageId = ?'
dao = Path('app/build/generated/ksp/debug/java/ai/roleplay/data/db/dao/MessageDao_Impl.java').read_text()
assert all(q in dao for q in (insert, pin))
for case, expected in [('missing', 0), ('deleted', 1), ('visible', 1)]:
    c = sqlite3.connect(':memory:', isolation_level=None)
    c.execute('PRAGMA foreign_keys=ON')
    for e in entities:
        name = e['tableName']
        if name in ('conversations','messages','branches','message_versions','branch_messages'):
            for ddl in [e['createSql']] + [i['createSql'] for i in e.get('indices', [])]:
                c.execute(ddl.replace('${TABLE_NAME}', name))
    c.execute("INSERT INTO conversations(id,title,mode,activeBranchId,archived,createdAt,updatedAt) VALUES('c','稿','CHAT','B',0,1,1)")
    c.execute("INSERT INTO messages VALUES('m','c',NULL,'AGENT',1)")
    c.execute(insert, ('a','m','原稿','text','{}','AI_GENERATION',None,None,None,1))
    for b in ['A','B']:
        c.execute('INSERT INTO branches VALUES(?,?,?,?,?,?,?,?)',(b,'c',b,None,None,None,int(b=='A'),1))
        if b == 'A' or case != 'missing':
            c.execute('INSERT INTO branch_messages VALUES(?,?,?,?,?,?,?)',(b,1,'m','a',int(b=='B' and case=='deleted'),1,0))
    c.execute(insert, ('n','m','改稿','text','{}','USER_EDIT','a' if case=='visible' else None,None,None,2))
    n = c.execute(pin,('n','B','m')).rowcount
    visible = c.execute("SELECT versionId FROM branch_messages WHERE branchId='B' AND deleted=0").fetchall()
    print(case,n,visible, c.execute('SELECT branchId,versionId,deleted FROM branch_messages ORDER BY branchId').fetchall())
    assert n == expected and visible == ([('n',)] if case=='visible' else [])
    assert c.execute('SELECT COUNT(*) FROM message_versions').fetchone()[0] == 2
    assert not c.execute('PRAGMA foreign_key_check').fetchall()
    c.close()
```

预期输出（分支 B 的受影响行数、有效版本列表、最后为两分支物理行）：

```text
missing 0 [] [('A', 'a', 0)]
deleted 1 [] [('A', 'a', 0), ('B', 'n', 1)]
visible 1 [('n',)] [('A', 'a', 0), ('B', 'n', 0)]
```

三种情况都保留两行版本且通过外键检查。不是每个未被 pin 的历史版本都是异常；问题是保存时没有发现目标已不再是当初的活动行。真实设备仍需用专用测试库验证交互顺序和用户反馈，勿碰用户数据。
