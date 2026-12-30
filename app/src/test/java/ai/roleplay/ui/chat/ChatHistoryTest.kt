package ai.roleplay.ui.chat

import ai.roleplay.core.model.ConversationMode
import ai.roleplay.core.model.SpeakerType
import ai.roleplay.core.model.VersionSource
import ai.roleplay.data.db.dao.RegistryDao
import ai.roleplay.data.db.entity.CitationEntity
import ai.roleplay.domain.agent.CitationRegistry
import ai.roleplay.domain.agent.FakeRegistryDao
import ai.roleplay.domain.agent.SearchToolRegistry
import ai.roleplay.domain.repo.BranchRow
import ai.roleplay.domain.repo.ConversationRow
import ai.roleplay.domain.repo.InMemoryMessageStore
import ai.roleplay.domain.repo.MessageRow
import ai.roleplay.domain.repo.MessageVersionRow
import ai.roleplay.domain.runtime.ToolCallRequest
import ai.roleplay.domain.tools.SearchOutcome
import ai.roleplay.domain.tools.SearchProvider
import ai.roleplay.domain.tools.SearchProviderKind
import ai.roleplay.domain.tools.SearchResult
import ai.roleplay.ui.components.rendering.CitationOutcome
import ai.roleplay.ui.components.rendering.FoldParser
import ai.roleplay.ui.components.rendering.bodyReferences
import ai.roleplay.ui.components.rendering.sourceCards
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class ChatHistoryTest {
    private val db = FakeRegistryDao()
    private val store = InMemoryMessageStore().apply {
        createConversation(ConversationRow("c", "test", ConversationMode.CHAT, "main"))
        createBranch(BranchRow("main", "c", "main", null, null, true))
        createBranch(BranchRow("fork", "c", "fork", null, null, false))
    }

    private fun add(id: String, body: String, branch: String = "main", type: SpeakerType = SpeakerType.AGENT) {
        store.createMessage(MessageRow(id, "c", null, type))
        store.createVersion(MessageVersionRow("v$id", id, body, VersionSource.AI_GENERATION, null))
        store.appendToBranch(branch, id, "v$id")
    }

    private fun history(dao: RegistryDao = db, page: Int = 200) = ChatHistory("c", store, dao, { row ->
        val type = SpeakerType.valueOf(row.speakerType!!)
        ChatUiMessage(row.messageId, row.content!!, type == SpeakerType.USER, type)
    }, page)

    private fun item(id: String, cid: String = "c", created: Long = 0) =
        CitationEntity(id = id, kind = "url", name = id, conversationId = cid, createdAt = created)

    @Test fun searchToolThroughRegistrationSavedAnswerAndVisibleProjection() = runBlocking {
        val provider = object : SearchProvider {
            override val id = "fake"
            override val label = "fake"
            override val available = true
            override val kind = SearchProviderKind.API
            override suspend fun search(query: String, maxResults: Int) = SearchOutcome.Success(listOf(
                SearchResult("正文出处", "https://site.test/story", "摘录"),
                SearchResult("未引用的结果", "https://site.test/other", "其他"),
            ), 1)
        }
        val request = ToolCallRequest("call", "web_search", """{"query":"事例"}""", runId = "run-123456", stepId = "step-12345")
        val result = SearchToolRegistry(listOf(provider), { error("unexpected fetch") }).execute(request)
        assertFalse(result.isError)
        val counts = CitationRegistry(db).register("c", request.runId!!, request.stepId!!, request.name, 1, result.resourcesJson)
        assertEquals(2, counts.citations)
        // 测试回答只复制真实工具返回的第一个标记；不自行派生 id，不把整份工具输出当作回答。
        val marker = result.content.lineSequence().map(String::trim).first { it.startsWith("[ref:") }
        val answer = "依据见 $marker。"
        add("reply", answer)
        repeat(2) {
            val session = history()
            session.reload()
            val window = session.window.value
            val message = window.messages.single()
            assertEquals(answer, message.content)
            val refs = bodyReferences(FoldParser.parse(message.content, message.id))
            val card = sourceCards(refs, window::lookup).single()
            assertEquals(marker, "[ref:${card.id}]")
            assertEquals("正文出处", card.title)
            assertEquals("https://site.test/story", card.url)
            assertTrue(sourceCards(bodyReferences(FoldParser.parse("不带标记的回答", "other")), window::lookup).isEmpty())
        }
    }

    @Test fun supplementalReadBatchesAreScopedAndFailIndependently() = runBlocking {
        val calls = mutableListOf<Int>()
        val dao = object : RegistryDao by db {
            override fun citationsOfConversation(cid: String, limit: Int) = emptyList<CitationEntity>()
            override fun citationsByIds(ids: List<String>, cid: String): List<CitationEntity> {
                assertEquals("c", cid)
                calls += ids.size
                if (calls.size == 2) error("db error")
                return db.citationsByIds(ids, cid)
            }
        }
        add("q", "[ref:never-request-user]", type = SpeakerType.USER)
        add("a", (0..1800).joinToString(" ") { "[ref:r$it]" } + " [ref:r0]")
        db.upsertCitation(item("r0"))
        db.upsertCitation(item("r1", "other"))
        db.upsertCitation(item("r1800"))
        val session = history(dao)
        session.reload()
        val snapshot = session.window.value
        assertEquals(listOf(900, 900, 1), calls)
        assertTrue(snapshot.lookup("r0") is CitationOutcome.Found)
        assertEquals(CitationOutcome.Missing, snapshot.lookup("r1"))
        assertTrue(snapshot.lookup("r900") is CitationOutcome.Failed)
        assertTrue(snapshot.lookup("r1800") is CitationOutcome.Found)
        session.refreshCitations()
        assertEquals(CitationOutcome.Missing, session.window.value.lookup("r900"))
        assertTrue(snapshot.lookup("r900") is CitationOutcome.Failed)
    }

    @Test fun oldPagesStayLoadedAcrossEmptyTurnsAndNewRegistrations() = runBlocking {
        db.citations += item("old")
        db.citations += item("jsx")
        repeat(2000) { db.citations += item("recent$it", created = 1) }
        add("1", "[ref:old]\n<cite ref='jsx'/>")
        add("2", "[ref:future]")
        val session = history(page = 1)
        session.reload()
        assertEquals(1, session.window.value.floor)
        session.older()
        val loaded = session.window.value
        assertTrue(loaded.lookup("old") is CitationOutcome.Found)
        assertTrue(loaded.lookup("jsx") is CitationOutcome.Found)
        assertEquals(CitationOutcome.Missing, loaded.lookup("future"))
        db.upsertCitation(item("future", created = 2))
        session.refreshCitations()
        val now = session.window.value
        assertEquals(0, now.floor)
        assertEquals(listOf("1", "2"), now.messages.map { it.id })
        assertTrue(now.lookup("old") is CitationOutcome.Found)
        assertTrue(now.lookup("future") is CitationOutcome.Found)
    }

    @Test fun pageInFlightPublishesNoFalseMissingAndCannotOverwriteFollowingRefresh() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val release = CountDownLatch(1)
        val dao = object : RegistryDao by db {
            override fun citationsByIds(ids: List<String>, cid: String): List<CitationEntity> {
                started.complete(Unit)
                check(release.await(10, TimeUnit.SECONDS))
                return listOf(item("earlier"))
            }
        }
        add("old", "[ref:earlier]")
        add("new", "正文")
        add("fork-message", "[ref:fork-id]", "fork")
        val session = history(dao, 1)
        session.reload()
        val before = session.window.value
        val pending = launch { session.older() }
        val next = try {
            withTimeout(10_000) { started.await() }
            assertSame(before, session.window.value)
            assertEquals(listOf("new"), before.messages.map { it.id })
            store.setActiveBranch("c", "fork")
            db.upsertCitation(item("fork-id"))
            launch(start = CoroutineStart.UNDISPATCHED) { session.reload() }.also { assertFalse(it.isCompleted) }
        } finally {
            release.countDown()
        }
        pending.join()
        next.join()
        val after = session.window.value
        assertEquals("fork", after.branchId)
        assertEquals(listOf("fork-message"), after.messages.map { it.id })
        assertTrue(after.lookup("fork-id") is CitationOutcome.Found)
    }

    @Test fun branchSwitchDuringFetchDiscardsOutdatedPageEvenBeforeNextReload() = runBlocking {
        add("old", "[ref:source]")
        add("recent", "正文")
        val dao = object : RegistryDao by db {
            override fun citationsByIds(ids: List<String>, cid: String): List<CitationEntity> {
                store.setActiveBranch("c", "fork")
                return listOf(item("source"))
            }
        }
        val session = history(dao, 1)
        session.reload()
        val before = session.window.value
        session.older()
        assertSame(before, session.window.value)
        session.reload()
        assertEquals("fork", session.window.value.branchId)
        assertTrue(session.window.value.messages.isEmpty())
    }

    @Test fun concurrentOlderAndSearchUseCurrentFloorWithoutBranchMixing() = runBlocking {
        repeat(15) { add("$it", "body") }
        val session = history(page = 1)
        session.reload()
        val one = launch { session.older() }
        val two = launch { session.older() }
        one.join(); two.join()
        assertEquals(listOf("12", "13", "14"), session.window.value.messages.map { it.id })
        session.older(target = 1)
        assertEquals(2, session.window.value.floor)
        session.older(target = 2)
        assertEquals(1, session.window.value.floor)
        val before = session.window.value
        store.setActiveBranch("c", "fork")
        session.older()
        assertSame(before, session.window.value)
    }

    @Test fun preloadFailureIsNotMissingAndCancellationNeverPublishes() = runBlocking {
        var cancel = false
        val dao = object : RegistryDao by db {
            override fun citationsOfConversation(cid: String, limit: Int): List<CitationEntity> {
                if (!cancel) error("do not display DB internals")
                return emptyList()
            }
            override fun citationsByIds(ids: List<String>, cid: String): List<CitationEntity> = throw CancellationException()
        }
        add("a", "[ref:x]")
        val session = history(dao)
        assertEquals(CitationOutcome.Loading, session.window.value.lookup("x"))
        session.reload()
        val failed = session.window.value
        assertEquals(CitationOutcome.Failed("引用预载失败"), failed.lookup("x"))
        cancel = true
        try { session.reload(); fail("cancellation swallowed") } catch (_: CancellationException) { }
        assertSame(failed, session.window.value)
    }
}
