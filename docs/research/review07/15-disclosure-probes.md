# 研究附录：从合成资料到本地请求、重读与分享

[14 结论及限制](14-document.md)。这是用于**确认当前表现**的反例，不是产品修复、合规验收或项目测试增量。只用全新临时 `git archive 99e14cd` 副本，`app` 与 `6228b71` 相同；自行按本机 SDK 路径在副本配置 `local.properties`。不要使用用户文档、配置、备份、手机或任何真实模型。先在副本中运行：

```sh
./gradlew --offline --no-build-cache :app:testDebugUnitTest :app:assembleDebug
```

## 1　JVM

保存以下唯一 Kotlin 块至**副本** `app/src/test/java/ai/roleplay/ui/chat/Review07DocumentTest.kt`，再运行：

```sh
./gradlew --offline --no-build-cache :app:testDebugUnitTest \
  --tests 'ai.roleplay.ui.chat.Review07DocumentTest'
```

`build` 和部分调用顺序是对 `ChatScreen` 无角色、有绑定、无工具分支的最小拼装，不是启动 VM。使用生产路由判断、提示构造器、搜索附加、历史、无工具 Agent 回复、适配器、内存消息库、Markdown 构造器；角色等 DAO 只给空列表，知识 DAO 只模拟 enabled 过滤。OkHttp **应用拦截器**消费实际 RequestBody，不调用 `proceed`；回包固定，绝不代表模型确实读取或引用。`importBoundary` 和 `inspector` 中 UI 表达式只做等价摘录。图片是直接传参构造的合成字符串，不是聊天已能选图。

~~~~~kotlin
package ai.roleplay.ui.chat

import ai.roleplay.core.model.*
import ai.roleplay.data.db.dao.*
import ai.roleplay.data.db.entity.*
import ai.roleplay.data.provider.*
import ai.roleplay.domain.agent.*
import ai.roleplay.domain.context.ContextBuilder
import ai.roleplay.domain.export.ConversationExporter
import ai.roleplay.domain.generation.GenerationContext
import ai.roleplay.domain.memory.PostTurnUpdater
import ai.roleplay.domain.prompt.RoleplayPromptBuilder
import ai.roleplay.domain.provider.*
import ai.roleplay.domain.repo.*
import ai.roleplay.domain.usecase.*
import java.io.IOException
import java.lang.reflect.Proxy
import kotlinx.coroutines.runBlocking
import okhttp3.*
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Test

class Review07DocumentTest {
    private val question = "周五读书夜几点开始？"
    private val marker = "DOC-ALPHA"
    private val file = KnowledgeFileEntity("doc-A", "通知.md",
        "本周五读书夜改为晚八点入场，旧通知作废。$marker")
    private var files = listOf(file)
    private val history = listOf(ChatMessage("user", question, sourceVersionId = "v1"))
    private val builds = mutableListOf<PromptBuildEntity>()
    private inline fun <reified D> dao(): D = Proxy.newProxyInstance(
        D::class.java.classLoader, arrayOf(D::class.java)
    ) { _, method, args ->
        when (method.name) {
            "allEnabled" -> files.filter { it.enabled }
            "insertBuild" -> { builds.add(args!![0] as PromptBuildEntity); null }
            "forConversation", "scenesOf", "of", "allPresets" -> emptyList<Any>()
            else -> error(method.name)
        }
    } as D
    private val builder = RoleplayPromptBuilder(dao(), dao(), dao(), dao(), dao(), dao())
    private val agent = AgentEntity("a", "排期", null, "custom", "只回答时间。", "other",
        memoryScopeJson = """{"ownerOnly":true}""")
    private val conv = ConversationRow("c", "排期", ConversationMode.CHAT, "b",
        modelConfigId = "base", settingsJson = """{"agentId":"a"}""")
    private fun build(h: List<ChatMessage> = history, cid: String = "c", id: String = agent.id,
                      extra: Int = 0) = builder.buildFor(cid, null, h, systemBase = agent.prompt,
        budgetTokens = 2400, agentId = id, memoryScopeJson = agent.memoryScopeJson,
        requestExtraTokens = extra)
    private fun store() = InMemoryMessageStore().apply {
        createConversation(conv)
        createBranch(BranchRow("b", "c", "主", null, null, true))
    }
    private fun hits(q: String) = builder.knowledgeHits("c", listOf(ChatMessage("user", q)))
    private val captured = mutableListOf<JSONObject>()
    private val url = "https://archive.invalid"
    private fun client(body: String? = null) = OkHttpClient.Builder().addInterceptor { chain ->
        val buffer = Buffer()
        checkNotNull(chain.request().body).writeTo(buffer)
        captured += JSONObject(buffer.readUtf8())
        if (body == null) throw IOException("offline fixture")
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
            .code(200).message("test").body(body.toResponseBody()).build()
    }.build()
    private val success = """{"choices":[{"message":{"content":"晚八点"}}],"content":[{"type":"text","text":"晚八点"}],"candidates":[{"content":{"parts":[{"text":"晚八点"}]}}],"output":[{"type":"message","content":[{"type":"output_text","text":"晚八点"}]}]}"""
    private fun providers(): List<ModelProvider> = listOf(
        OpenAiCompatProvider(url,"unused",client(success)), AnthropicProvider(url,"unused",client(success)),
        GeminiProvider(url,"unused",client(success)), CodexResponsesProvider(url,"unused",client(success)))
    private fun JSONObject.first(key: String) = getJSONArray(key).getJSONObject(0)
    private val target = AgentReplyTarget("c", "b", "a", "other")

    @Test fun fourBodiesAndOnePlainHistory() = runBlocking {
        val s = store()
        InsertDeleteUseCase(s).appendMessage("c", question, SpeakerType.USER)
        val ctx = checkNotNull(GenerationContext.capture(s, "c"))
        check(routeGeneration(ctx) { agent } == GenerationRoute.Bound(agent))
        check(routeGeneration(ctx) { null } == GenerationRoute.Plain)
        check(routeGeneration(GenerationContext(conv.copy(settingsJson = "{}"))) { agent } == GenerationRoute.Plain)
        val h = ContextBuilder(s).buildRequestMessages("c", branchId = "b")
        check(h.single().content == question && h.single().images.isEmpty())
        val built = build(h)
        val req = ChatRequest(TurnMessages(built.messages, null).request, "other")
        providers().forEach { provider ->
            runAgentReply(target, req, provider, null) { check(it.content == "晚八点") }
        }
        check(captured.size == 4)
        val (o,a,g,c) = captured
        check(o.first("messages").getString("role") == "system" && c.first("input").getString("role") == "system")
        val systems = listOf(o.first("messages").getString("content"), a.getString("system"),
            g.getJSONObject("systemInstruction").first("parts").getString("text"),
            c.first("input").first("content").getString("text"))
        check(systems.all { it == agent.prompt + "\n\n[通知.md] " + file.content })
        check(captured.all { question in it.toString() && file.id !in it.toString() })
        providers().first().generate(ChatRequest(h, "base"))
        check(marker !in captured.last().toString() && question in captured.last().toString())
    }

    @Test fun scopeAndDisabledControl() {
        val x = build()
        val y = build(cid = "another", id = "another-agent")
        check(x.messages == y.messages && marker in x.messages.first().content)
        files = listOf(file.copy(enabled = false))
        check(build().messages.none { marker in it.content })
        check(marker in x.messages.first().content)
    }

    @Test fun tailWinsButIsAbsent() {
        val tail = "甲".repeat(400) + "周五读书夜晚八点"
        files = listOf(file.copy(content = tail))
        check(hits(question).single() == "[通知.md] " + "甲".repeat(400))
        check("晚八点" !in build().messages.first().content)
        check(hits("那结束呢？").isEmpty())
        check(build(history + ChatMessage("user", "那结束呢？")).modules.none { it.type == "knowledge" })
    }

    @Test fun shortFactsAndTokenization() {
        files = listOf(file.copy(content = "周五读书夜 20:00\n\nabc\n\n" + "海".repeat(22)))
        check(hits(question).isEmpty())
        check(RoleplayPromptBuilder.extractTerms("20:00 2027-01-01 雨").isEmpty())
        val crowded = "读书夜 " + (0 until 24).joinToString(" ") { "Z" + ('A' + it) }
        check(RoleplayPromptBuilder.extractTerms(crowded).size == 24)
        check(RoleplayPromptBuilder.extractTerms(crowded).none { "读" in it })
        files = listOf(file.copy(content = "the theatre schedule changed today"))
        check(hits("he").size == 1)
    }

    @Test fun equalScoreAndSameName() {
        val three = (1..3).map { file.copy(id = "id$it", content = file.content + "-$it") }
        files = three
        check(hits(question).map { it.last() } == listOf('1','2'))
        files = three.reversed()
        check(hits(question).map { it.last() } == listOf('3','2'))
        files = listOf(file, file.copy(id = "id2"), three.last())
        val h = hits(question)
        check(h.size == 2 && h.distinct().size == 1)
    }

    @Test fun inspector() {
        files = listOf(file.copy(content = "读书夜" + "甲".repeat(390)),
            file.copy(id = "doc-B", content = "读书夜SECOND" + "乙".repeat(380)))
        val r = build(listOf(ChatMessage("user", "读书夜" + "丙".repeat(2200))))
        val k = r.modules.single { it.type == "knowledge" }
        check(k.truncated && k.details.size == 2 && "SECOND" !in k.content)
        check(r.messages.none { "SECOND" in it.content })
        builder.recordBuild("c", "a", r)
        val record = builds.single()
        check("命中段落 #2" in record.modulesJson)
        val preview = JSONArray(record.finalMessagesJson).getJSONObject(0)
        check(preview.getBoolean("redacted") && preview.optString("role").isEmpty() && preview.optString("content").isEmpty())
        builder.recordBuild("c", "a", r, keepFullBody = true)
        check("甲" in builds.last().finalMessagesJson && "SECOND" !in builds.last().finalMessagesJson)
    }

    @Test fun importBoundary() {
        val raw = "甲".repeat(199999) + "🌱" + marker
        val text = raw.byteInputStream().bufferedReader().readText()
        check(text.length > 200000 && text.endsWith(marker))
        check(text.take(200000).last().isHighSurrogate())
        val bytes = byteArrayOf(65, -1, 66)
        check(bytes.inputStream().bufferedReader().readText() == "A\uFFFDB")
        files = listOf(file.copy(content = "读书夜" + "甲".repeat(396) + "🌱"))
        check(hits(question).single().last().isHighSurrogate())
    }

    @Test fun searchVersusAutomaticExtraction() {
        val search = TurnSearch("v1", "WEB-DIFFERENT")
        val b = builder.buildFor("c", null, history, requestExtraTokens = search.tokens)
        builder.recordBuild("c", null, b, keepFullBody = true)
        val t = TurnMessages(b.messages, search)
        check("WEB-DIFFERENT" in t.request.last().content && t.request.last().requestOnly)
        check(marker in t.request.first().content && !t.request.first().requestOnly)
        val saved = builds.single().finalMessagesJson
        check(marker in saved && "WEB-DIFFERENT" !in saved)
        val extraction = PostTurnUpdater.extractionRequest("other", "s", "ctx", t.afterReply("ok"))
        check(marker in extraction.messages.last().content && "WEB-DIFFERENT" !in extraction.messages.last().content)
        check(runCatching { TurnMessages(b.messages, TurnSearch("obsolete", "none")) }.isFailure)
    }

    @Test fun failedAttemptChangedRetryAndShare() = runBlocking {
        val s = store()
        val insert = InsertDeleteUseCase(s)
        insert.appendMessage("c", question, SpeakerType.USER)
        fun make(): ChatRequest {
            val b = build(ContextBuilder(s).buildRequestMessages("c"))
            builder.recordBuild("c", "a", b)
            return ChatRequest(b.messages, "other")
        }
        val failed = runCatching {
            runAgentReply(target, make(), OpenAiCompatProvider(url,"unused",client()), null) { error("commit") }
        }
        check(failed.exceptionOrNull()?.message?.contains("offline fixture") == true)
        check(captured.size == 1 && marker in captured.single().toString())
        check(builds.size == 1 && s.branchMessagesWithContent("b").size == 1)
        files = listOf(file.copy(id = "doc-B", content = file.content.replace(marker,"DOC-BETA")))
        runAgentReply(target, make(), providers().first(), null) { target.append(insert, it) }
        check(builds.size == 2 && captured.size == 2 && "DOC-BETA" in captured.last().toString())
        check(marker !in captured.last().toString())
        val rows = s.branchMessagesWithContent("b")
        check(rows.size == 2 && rows.last().metadataJson == "{}")
        val h = ContextBuilder(s).buildRequestMessages("c")
        check(h.map { it.content } == listOf(question, "晚八点"))
        val md = ConversationExporter.buildMarkdown("排期", rows, { null }, 0)
        check("晚八点" in md && "DOC-BETA" !in md && "通知.md" !in md)
    }

    @Test fun regenerateAndContinueInputs() {
        val s = store()
        val insert = InsertDeleteUseCase(s)
        insert.appendMessage("c", question, SpeakerType.USER)
        val mid = target.append(insert, AgentReply("复述 $marker", null))
        val cb = ContextBuilder(s)
        val regenerate = cb.buildRequestMessages("c", upToMessageId = mid, branchId = "b")
        check(regenerate.single().content == question)
        val rows = s.branchMessagesWithContent("b").filterNot { it.isAgentDraft() }
        check(marker in rows.last().content.orEmpty())
        check(marker in ConversationExporter.buildMarkdown("排期", rows, { null }, 0))
        val r = RegenerateUseCase(s, cb, providers().first()).writeVersion("c", mid, "新答", modelConfigId = "base", branchId = "b")
        check(r.modelConfigId == "base" && s.branchMessagesWithContent("b").last().speakerId == "a")
        check(cb.buildRequestMessages("c").last().content == "新答")
    }

    @Test fun imageShapesWithoutPicker() {
        val local = "content://unit.invalid/id/42"
        val web = "https://unit.invalid/a.png"
        val data = "data:image/png;base64,YQ=="
        val r = ChatRequest(listOf(ChatMessage("user", "图", images = listOf(local, web, data))), "m")
        providers().forEach { it.generate(r) }
        val (o,a,g,c) = captured
        check(o.first("messages").getJSONArray("content").getJSONObject(1).getJSONObject("image_url").getString("url") == local)
        check(c.first("input").getJSONArray("content").getJSONObject(1).getString("image_url") == local)
        val anthropic = a.first("messages").getJSONArray("content")
        val gemini = g.first("contents").getJSONArray("parts")
        check(anthropic.length() == 3 && !a.toString().contains("unit.invalid/id/42"))
        check(gemini.length() == 3 && !g.toString().contains("unit.invalid/id/42"))
        check(anthropic.getJSONObject(1).getJSONObject("source").getString("url") == web)
        check(gemini.getJSONObject(1).getJSONObject("file_data").getString("mime_type") == "image/jpeg")
        check(captured.all { "YQ==" in it.toString() })
    }
}
~~~~~

## 2　宿主内存 SQLite

表定义与 `AppDatabase:204` 核对；四条 DAO 语句同本轮副本的 KSP `KnowledgeDao_Impl.java:37,55,94,131`，其中 `all` 还读取正文，列表再只取 ID、名称和 enabled。用 Python 3 标准库执行；事务只模拟 SQL 次序，不模拟 Android Room 调度。`reverse_unordered_selects` 仅制造不同且合法的无序遍历，并非声称应用切了此开关。原文均为合成标记。

```python
import sqlite3
c = sqlite3.connect(':memory:', isolation_level=None)
c.execute('CREATE TABLE IF NOT EXISTS knowledge_files (id TEXT PRIMARY KEY NOT NULL, name TEXT NOT NULL, content TEXT NOT NULL, enabled INTEGER NOT NULL, createdAt INTEGER NOT NULL)')
put = 'INSERT OR REPLACE INTO `knowledge_files` (`id`,`name`,`content`,`enabled`,`createdAt`) VALUES (?,?,?,?,?)'
delete = 'DELETE FROM knowledge_files WHERE id = ?'
enabled = 'SELECT * FROM knowledge_files WHERE enabled = 1'
all_rows = 'SELECT * FROM knowledge_files ORDER BY createdAt DESC'
def ids(sql):
    return [r[0] for r in c.execute(sql)]
for n in (1, 2, 3):
    c.execute(put, (str(n), '通知.md', '读书夜' + '甲' * 19 + str(n), 1, n))
before = ids(enabled)
shown = ids(all_rows)
c.execute('PRAGMA reverse_unordered_selects = ON')
after = ids(enabled)
assert shown == ids(all_rows) == ['3', '2', '1']
assert set(before[:2]) != set(after[:2])
c.execute('PRAGMA reverse_unordered_selects = OFF')
# 读到 1 后，删除与切换开关的写入交错；按生产的整行 upsert 写旧副本。
saved = next(row for row in c.execute(all_rows) if row[0] == '1')
c.execute(delete, ('1',))
assert '1' not in ids(all_rows)
c.execute(put, (*saved[:3], 0, saved[4]))
assert '1' in ids(all_rows) and '1' not in ids(enabled)
# 再次读取该停用行；模拟同步到同 ID 新正文后，上一份开关写迟到。
stale = next(row for row in c.execute(all_rows) if row[0] == '1')
c.execute(put, ('1', '修订.md', 'REVISED', 0, 4))
c.execute(put, (*stale[:3], 1, stale[4]))
assert next(r for r in c.execute(enabled) if r[0] == '1') == saved
print(sqlite3.sqlite_version, shown, before, after, 'restored-disabled / replaced-revision')
```

后两例说明**给定交错**的 SQL 结果，不证明用户曾这样操作、设备必出现该时序或已删除原文件。删除动作针对应用表中的副本。停用后依然存在于 `all()`，也就仍在以它为输入的全量备份范围；停用不是抹除。
