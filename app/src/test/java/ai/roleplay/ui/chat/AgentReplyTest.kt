package ai.roleplay.ui.chat

import ai.roleplay.core.error.ErrorClassifier
import ai.roleplay.core.model.ConversationMode
import ai.roleplay.core.model.SpeakerType
import ai.roleplay.domain.agent.AgentLoopOrchestrator
import ai.roleplay.domain.agent.AgentReply
import ai.roleplay.domain.agent.AgentReplyTarget
import ai.roleplay.domain.agent.AgentRunUseCase
import ai.roleplay.domain.agent.BindingLookup
import ai.roleplay.domain.agent.BindingProjection
import ai.roleplay.domain.agent.BindingRead
import ai.roleplay.domain.agent.BindingUse
import ai.roleplay.domain.agent.CitationRegistry
import ai.roleplay.domain.agent.FakeAgentRunDao
import ai.roleplay.domain.agent.FakeRegistryDao
import ai.roleplay.domain.agent.ToolExecutor
import ai.roleplay.domain.agent.VersionBindings
import ai.roleplay.domain.agent.runAgentReply
import ai.roleplay.domain.context.ContextBuilder
import ai.roleplay.domain.provider.ChatMessage
import ai.roleplay.domain.provider.ChatRequest
import ai.roleplay.domain.provider.ModelProvider
import ai.roleplay.domain.provider.StreamResult
import ai.roleplay.domain.provider.ToolCall
import ai.roleplay.domain.provider.Usage
import ai.roleplay.domain.repo.BranchRow
import ai.roleplay.domain.repo.ConversationRow
import ai.roleplay.domain.repo.InMemoryMessageStore
import ai.roleplay.domain.runtime.RunStatus
import ai.roleplay.domain.runtime.ToolResult
import ai.roleplay.domain.usecase.InsertDeleteUseCase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/** 真实编排器 → 绑定/群聊共同的提交边界 → 消息与版本 → 重开提示和下轮上下文。 */
class AgentReplyTest {
    private val store = InMemoryMessageStore().apply {
        createConversation(ConversationRow("c", "test", ConversationMode.CHAT, "a"))
        createBranch(BranchRow("a", "c", "main", null, null, true))
        createBranch(BranchRow("b", "c", "fork", null, null, false))
    }
    private val db = FakeAgentRunDao()
    private val insert = InsertDeleteUseCase(store)
    private val target = AgentReplyTarget("c", "a", "agent", "model")
    private val request = ChatRequest(listOf(ChatMessage("user", "问题")))
    private val writes = mutableListOf<AgentReply>()
    private val call = ToolCall("t", "search", "{}")
    private val loop = AgentLoopOrchestrator(
        AgentRunUseCase(db), ToolExecutor { ToolResult(it.id, "工具原始数据") }, clock = { 0L },
    )
    private fun provider(stream: (ChatRequest, (String, String) -> Unit) -> StreamResult) = object : ModelProvider {
        override val providerId = "script"
        override fun generate(request: ChatRequest) = error("unexpected generate")
        override fun stream(request: ChatRequest, onChunk: (String, String) -> Unit) = stream.invoke(request, onChunk)
    }

    private fun timeout(body: String) = provider { req, emit ->
        val text = if (req.messages.last().role == "tool") body else "前一轮前导"
        emit(text, "思考")
        StreamResult(text, "思考", Usage(2, 1, 1, 3), listOf(call))
    }

    private fun write(reply: AgentReply) {
        writes += reply
        target.append(insert, reply)
    }

    @Test fun onlySuccessfulToolReceiptsReachTheirGroupReplyVersion() = runBlocking {
        val group = target.copy(characterId = "role")
        val registry = FakeRegistryDao(store, db)
        val registered = AgentLoopOrchestrator(
            AgentRunUseCase(db), ToolExecutor {
                val raw = if (it.id == "ok") {
                    """[{"name":"私有资源","kind":"url","uri":"https://example.test","snippet":"摘要"}]"""
                } else """[{"name":"私有资源"}]"""
                ToolResult(it.id, "原始工具结果", isError = it.id == "bad", resourcesJson = raw)
            }, citationRegistry = CitationRegistry(registry),
        )
        val p = provider { req, _ ->
            if (req.messages.last().role == "tool") StreamResult("完成", "思考", null)
            else StreamResult("", "", null, listOf(
                ToolCall("bad", "web_search", "{}"), ToolCall("ok", "web_search", "{}"),
                ToolCall("also", "image_search", "{}"),
            ))
        }
        runAgentReply(group, request, p, registered) { group.append(insert, it) }
        val row = store.branchMessagesWithContent("a").single()
        val meta = JSONObject(row.metadataJson!!)
        assertEquals(db.runs.keys.single(), meta.getString("runId"))
        assertEquals(1, meta.getInt("toolLoops"))
        assertTrue("缺少当前消息版本的步骤归属", meta.has("bindingV1"))
        val receipt = meta.getJSONArray("bindingV1")
        assertEquals(listOf("c", row.messageId, row.versionId, "agent", "role"), (0..4).map { receipt.getString(it) })
        val steps = receipt.getJSONArray(5)
        assertEquals(2, steps.length())
        assertEquals(2, registry.bindings.size)
        val bindings = VersionBindings(registry) { it() }
        registry.bindings.forEachIndexed { i, entity ->
            val step = steps.getJSONArray(i)
            assertEquals(i + 2, step.getInt(0)) // 工具序号，不是 loop 序号
            assertEquals(if (i == 0) "web_search" else "image_search", step.getString(1))
            assertEquals(entity.stepId, step.getString(2))
            val hit = bindings.lookup("c", row.messageId, row.versionId, entity.refName) as BindingLookup.Matched
            assertEquals(entity.stepId, hit.step.stepId)
            val projection = hit.projection
            if (i == 0) {
                val field = (projection as BindingProjection.Ready).read("turn2websearch0[0].name", BindingUse.TEXT)
                assertEquals("私有资源", (field as BindingRead.Text).value)
            } else assertEquals(BindingProjection.InvalidPayload, projection) // 已登记且归属正确也不等于字段可用
        }
        assertEquals(BindingLookup.Undeclared, bindings.lookup("c", row.messageId, row.versionId, "turn1websearch0"))
        assertFalse(listOf("原始工具结果", "思考", "私有资源").any { row.metadataJson.contains(it) })
    }

    @Test fun groupTimeoutKeepsCurrentTextOnOriginalBranchAndNeverReplaysIt() = runBlocking {
        val group = target.copy(characterId = "role")
        insert.appendMessage("c", "问题", SpeakerType.USER)
        store.setActiveBranch("c", "b")
        val output = runAgentReply(group, request, timeout("本次内容"), loop, maxLoops = 1) { group.append(insert, it) }
        val row = store.branchMessagesWithContent("a").last()
        assertTrue(store.branchMessagesWithContent("b").isEmpty())
        assertEquals("本次内容", row.content)
        assertEquals("role", row.speakerId)
        assertEquals("CHARACTER", row.speakerType)
        assertEquals("model", store.getVersion(row.versionId)?.modelConfigId)
        val meta = JSONObject(row.metadataJson!!)
        assertTrue(meta.getBoolean("partial"))
        assertFalse(meta.has("bindingV1"))
        assertEquals("timeout", meta.getString("agentStatus"))
        val run = db.runs.values.single()
        assertEquals(run.id, meta.getString("runId"))
        assertEquals("agent", run.agentId)
        assertEquals("timeout", run.status)
        assertEquals("工具循环预算耗尽（1 轮上限），仅保留部分正文", agentNotice(meta, row.content!!))
        assertFalse(row.metadataJson.contains("思考"))
        val stats = group.stats("p", "name", "cfg", null, 1000, row.messageId, output, null)
        assertEquals("工具预算耗尽", stats.errorCategory)
        assertEquals(row.messageId, stats.messageId)
        assertEquals(6, stats.totalTokens)
        assertEquals(listOf("问题"), ContextBuilder(store).buildRequestMessages("c", branchId = "a").map { it.content })
    }

    @Test fun emptyTimeoutRetainsAStatusOnlyCardAndStats() = runBlocking {
        val output = runAgentReply(target, request, timeout("  "), loop, maxLoops = 1, commit = ::write)
        val row = store.branchMessagesWithContent("a").single()
        assertEquals("agent", row.speakerId)
        assertEquals("AGENT", row.speakerType)
        assertEquals("", row.content)
        assertTrue(agentNotice(JSONObject(row.metadataJson!!), "")!!.endsWith("没有输出正文"))
        assertTrue(ContextBuilder(store).effectiveHistory("c").isEmpty())
        assertTrue(ContextBuilder(store).buildRequestMessages("c").isEmpty())
        assertEquals("工具预算耗尽", target.stats("p", "n", "cfg", null, 1, row.messageId, output, null).errorCategory)
    }

    @Test fun cancelledIoSavesOnlyCurrentUnthrottledTextOnceAndPropagates() = runBlocking {
        var failures = 0
        val job = launch {
            val p = provider { req, emit ->
                if (req.messages.last().role != "tool") {
                    emit("调用工具前导", "思考 1")
                    StreamResult("调用工具前导", "", null, listOf(call))
                } else {
                    assertEquals("工具原始数据", req.messages.last().content)
                    emit("真正", "思考 2")
                    emit("正文", "")
                    cancel()
                    throw IOException("connection closed")
                }
            }
            runAgentReply(target, request, p, loop, onFailure = { failures++ }, commit = ::write)
            error("取消被吞")
        }
        job.join()
        assertTrue(job.isCancelled)
        assertEquals(0, failures)
        assertEquals(RunStatus.CANCELLED, writes.single().status)
        val row = store.branchMessagesWithContent("a").single()
        assertEquals("真正正文", row.content)
        assertFalse(JSONObject(row.metadataJson!!).has("bindingV1"))
        assertEquals("生成已停止，已保留部分正文", agentNotice(JSONObject(row.metadataJson!!), row.content!!))
        assertFalse(row.metadataJson.contains("思考"))
        assertTrue(ContextBuilder(store).buildRequestMessages("c").isEmpty())
        assertEquals("cancelled", db.runs.values.single().status)
        assertEquals("cancelled", db.steps.values.last().status)
        assertEquals("已停止", target.stats("p", "n", "cfg", null, 1, row.messageId, writes.single(), null).errorCategory)
    }

    @Test fun cancelledReasoningAfterToolCannotResurrectPriorText() = runBlocking {
        val p = provider { req, emit ->
            if (req.messages.last().role == "tool") {
                emit("  ", "只有思考")
                throw CancellationException("stop")
            }
            emit("上一轮", "")
            StreamResult("上一轮", "", null, listOf(call))
        }
        val e = runCatching { runAgentReply(target, request, p, loop, commit = ::write) }.exceptionOrNull()
        assertTrue(e is CancellationException)
        assertTrue(writes.isEmpty())
    }

    @Test fun cancelledDuringToolDoesNotCommitAPreambleOrRawToolResult() = runBlocking {
        val p = provider { _, emit ->
            emit("我去查一下", "")
            StreamResult("我去查一下", "", null, listOf(call))
        }
        val job = launch {
            val stopInTool = AgentLoopOrchestrator(AgentRunUseCase(db), ToolExecutor {
                cancel()
                ToolResult(it.id, "工具数据")
            })
            runAgentReply(target, request, p, stopInTool, commit = ::write)
        }
        job.join()
        assertEquals("cancelled", db.steps.values.last().status)
        assertEquals(1, db.steps.values.count { it.kind == "model_call" })
        assertTrue(writes.isEmpty())
    }

    @Test fun cancelledAfterProviderReturnUsesAuthoritativeTextNotDeltas() = runBlocking {
        launch {
            val p = provider { _, emit ->
                emit("短", "")
                cancel()
                StreamResult("权威全文", "思考", null)
            }
            runAgentReply(target, request, p, loop, commit = ::write)
        }.join()
        assertEquals("权威全文", writes.single().content)
        assertEquals(RunStatus.CANCELLED, writes.single().status)
    }

    @Test fun cancelledJustAsToolCallReturnsDoesNotWriteText() = runBlocking {
        launch {
            val p = provider { _, emit ->
                emit("非答案", "")
                cancel()
                StreamResult("非答案", "", null, listOf(call))
            }
            runAgentReply(target, request, p, loop, commit = ::write)
        }.join()
        assertTrue(writes.isEmpty())
        assertEquals(1, db.steps.size)
    }

    @Test fun stoppingDuringFinalCommitNeverDowngradesOrWritesTwice() = runBlocking {
        val p = provider { _, _ -> StreamResult("最终答案", "", null) }
        launch {
            runAgentReply(target, request, p, loop) { write(it); cancel() }
            error("不应继续下一轮")
        }.join()
        assertEquals(RunStatus.SUCCESS, writes.single().status)
        val row = store.branchMessagesWithContent("a").single()
        val meta = JSONObject(row.metadataJson!!)
        assertEquals("success", meta.getString("agentStatus"))
        assertNull(agentNotice(meta, row.content!!))
        assertEquals("最终答案", ContextBuilder(store).buildRequestMessages("c").single().content)
    }

    @Test fun stoppingDuringBudgetCardCommitPreservesTimeout() = runBlocking {
        launch {
            runAgentReply(target, request, timeout("部分"), loop, maxLoops = 1) { write(it); cancel() }
        }.join()
        assertEquals(RunStatus.TIMEOUT, writes.single().status)
        assertEquals("timeout", db.runs.values.single().status)
    }

    @Test fun anActiveCanceledErrorIsReallyAnError() = runBlocking {
        val failures = mutableListOf<Exception>()
        val p = provider { _, emit -> emit("错前增量", ""); throw IOException("Canceled by upstream") }
        val result = runCatching { runAgentReply(target, request, p, loop, onFailure = { failures += it }, commit = ::write) }
        assertEquals("Canceled by upstream", result.exceptionOrNull()?.message)
        assertEquals(result.exceptionOrNull(), failures.single())
        val stats = target.stats("p", "n", "cfg", null, 1, null, null, failures.single())
        assertEquals(ErrorClassifier.OTHER, stats.errorCategory)
        assertTrue(ErrorClassifier.isFailure(stats.errorCategory))
        assertEquals("failed", db.runs.values.single().status)
        assertTrue(writes.isEmpty())
    }

    @Test fun stoppedIsNotAnErrorButBudgetExhaustionIs() {
        assertFalse(ErrorClassifier.isFailure(null))
        assertFalse(ErrorClassifier.isFailure(ErrorClassifier.STOPPED))
        assertTrue(ErrorClassifier.isFailure("工具预算耗尽"))
        assertTrue(ErrorClassifier.isFailure(ErrorClassifier.CANCEL)) // 旧文本分类不能证明真是用户停止
    }

    @Test fun commitFailureDoesNotRetryOrReportProviderFailure() = runBlocking {
        var attempts = 0
        val p = provider { _, _ -> StreamResult("正文", "", null) }
        val result = runCatching {
            runAgentReply(target, request, p, loop, onFailure = { error("不属于生成错误") }) {
                attempts++
                throw IOException("local")
            }
        }
        assertEquals("local", result.exceptionOrNull()?.message)
        assertEquals(1, attempts)
    }

    @Test fun plainProviderHasNoInventedDraftOrRun() = runBlocking {
        val p = object : ModelProvider {
            override val providerId = "plain"
            override fun generate(request: ChatRequest): String = throw CancellationException("stop")
            override fun stream(request: ChatRequest, onChunk: (String, String) -> Unit) = error("unexpected stream")
        }
        val e = runCatching { runAgentReply(target, request, p, null, commit = ::write) }.exceptionOrNull()
        assertTrue(e is CancellationException)
        assertTrue(writes.isEmpty())
        assertTrue(db.runs.isEmpty())
    }

    @Test fun legacyMetadataAndUserRowsAreNotReclassified() {
        assertNull(agentNotice(JSONObject("""{"partial":true}"""), "旧中断"))
        assertNull(agentNotice(JSONObject("""{"partial":true,"agentStatus":"unknown"}"""), "其他"))
        val json = AgentReply("", null, RunStatus.TIMEOUT, "r", 999).metadataJson()
        assertFalse(agentNotice(JSONObject(json), "")!!.contains("999"))
        insert.appendMessage("c", "真实用户输入", SpeakerType.USER, metadataJson = json)
        insert.appendMessage("c", "普通正文", SpeakerType.AGENT, metadataJson = "{agentStatus")
        assertEquals(listOf("真实用户输入", "普通正文"), ContextBuilder(store).buildRequestMessages("c").map { it.content })
    }
}
