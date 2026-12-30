package ai.roleplay.domain.agent

import ai.roleplay.domain.provider.ChatMessage
import ai.roleplay.domain.provider.ChatRequest
import ai.roleplay.domain.provider.ModelProvider
import ai.roleplay.domain.provider.StreamResult
import ai.roleplay.domain.provider.ToolCall
import ai.roleplay.domain.provider.Usage
import ai.roleplay.domain.runtime.RunStatus
import ai.roleplay.domain.runtime.ToolCallRequest
import ai.roleplay.domain.runtime.ToolResult
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancelAndJoin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** W2 编排循环全路径：单轮/工具轮/工具失败续跑/循环上限/Provider 失败/onDelta 节流桥。 */
class AgentLoopOrchestratorTest {

    /** 队列 Provider：按序弹出预置 StreamResult（记录全部请求供断言）。 */
    private class QueuedProvider(vararg responses: StreamResult) : ModelProvider {
        override val providerId = "queued"
        val queue = ArrayDeque(responses.toList())
        val requests = mutableListOf<ChatRequest>()
        var explodeWith: Exception? = null
        override fun generate(request: ChatRequest): String = stream(request) { _, _ -> }.content
        override fun stream(request: ChatRequest, onChunk: (String, String) -> Unit): StreamResult {
            requests += request
            explodeWith?.let { throw it }
            val r = queue.removeFirstOrNull() ?: queue.lastOrNull() ?: StreamResult("", "", null)
            onChunk(r.content, r.reasoning)
            return r
        }
        override fun cancel() {}
    }

    /** 永远返回同一工具调用的 Provider（循环上限测试）。 */
    private class AlwaysToolProvider : ModelProvider {
        override val providerId = "always-tool"
        var calls = 0
        override fun generate(request: ChatRequest) = ""
        override fun stream(request: ChatRequest, onChunk: (String, String) -> Unit): StreamResult {
            calls++
            return StreamResult("", "", null, listOf(ToolCall("c$calls", "search", """{"q":"x"}""")))
        }
        override fun cancel() {}
    }

    private class RecordingExecutor(private val result: ToolResult? = ToolResult("x", "ok"), private val boom: String? = null) : ToolExecutor {
        val received = mutableListOf<ToolCallRequest>()
        override fun execute(request: ToolCallRequest): ToolResult {
            received += request
            boom?.let { throw IllegalStateException(it) }
            return result ?: ToolResult(request.id, "ok")
        }
    }

    private var t = 0L
    private fun clock(): Long { t += 50; return t }
    private var idSeq = 0
    private fun idGen(): String { idSeq++; return "id-$idSeq" }

    private fun newOrchestrator(dao: FakeAgentRunDao, executor: ToolExecutor) =
        AgentLoopOrchestrator(
            runUseCase = AgentRunUseCase(dao, clock = { clock() }, idGen = { idGen() }),
            toolExecutor = executor,
            idGen = { idGen() },
            clock = { clock() },
        )

    private val history = ChatRequest(listOf(ChatMessage("user", "你好")), "selected-model", mapOf("temperature" to 0.4))

    @Test
    fun singleTurnNoToolsSucceeds() {
        val dao = FakeAgentRunDao()
        val provider = QueuedProvider(StreamResult("你好！", "思考", Usage(5, 3, 0, 8)))
        val result = runBlocking { newOrchestrator(dao, RecordingExecutor()).runTurn("conv1", "ag1", history, provider) }
        assertEquals(RunStatus.SUCCESS, result.status)
        assertEquals("你好！", result.finalContent)
        assertEquals("思考", result.finalReasoning)
        assertEquals(0, result.loops)
        assertEquals(0, result.toolCallCount)
        val run = dao.getRun(result.runId)!!
        assertEquals("success", run.status)
        assertNotNull(run.finishedAt)
        val steps = dao.stepsOf(result.runId)
        assertEquals(1, steps.size)
        assertEquals("model_call", steps[0].kind)
        assertEquals("success", steps[0].status)
        assertEquals("""{"chars":3}""", steps[0].outputJson)
    }

    @Test
    fun toolTurnThenFinalAnswer() {
        val dao = FakeAgentRunDao()
        val provider = QueuedProvider(
            StreamResult("", "", null, listOf(ToolCall("c1", "search", """{"q":"天气"}"""))),
            StreamResult("今天晴。", "", null),
        )
        val executor = RecordingExecutor(ToolResult("c1", "今日晴，25 度"))
        val result = runBlocking { newOrchestrator(dao, executor).runTurn("conv1", "ag1", history, provider, maxLoops = 3) }
        assertEquals(RunStatus.SUCCESS, result.status)
        assertEquals("今天晴。", result.finalContent)
        assertEquals(2, provider.requests.size)
        provider.requests.forEach {
            assertEquals(history.modelConfigId, it.modelConfigId)
            assertEquals(history.params, it.params)
        }
        assertEquals(1, result.loops)
        assertEquals(1, result.toolCallCount)
        // 执行器收到正确请求（runId/stepId 关联由编排器写入——W2 协议轮新增）
        assertEquals(1, executor.received.size)
        val received = executor.received[0]
        assertEquals("c1", received.id)
        assertEquals("search", received.name)
        assertEquals("""{"q":"天气"}""", received.argumentsJson)
        assertNotNull(received.runId)
        assertNotNull(received.stepId)
        // 步骤：model_call → tool_call → model_call
        val steps = dao.stepsOf(result.runId)
        assertEquals(listOf("model_call", "tool_call", "model_call"), steps.map { it.kind })
        assertEquals(listOf("success", "success", "success"), steps.map { it.status })
        // 第二次模型请求的 messages 含工具结果（role=tool + toolCallId 回填）
        val secondReq = provider.requests[1]
        val toolMsg = secondReq.messages.first { it.role == "tool" }
        assertEquals("今日晴，25 度", toolMsg.content)
        assertEquals("c1", toolMsg.toolCallId)
        assertEquals("search", toolMsg.toolName)
        assertEquals("success", dao.getRun(result.runId)!!.status)
    }

    @Test
    fun toolFailureInjectedAndLoopContinues() {
        val dao = FakeAgentRunDao()
        val provider = QueuedProvider(
            StreamResult("", "", null, listOf(ToolCall("c1", "broken_tool", "{}"))),
            StreamResult("工具挂了，我用其他方式回答。", "", null),
        )
        val executor = RecordingExecutor(boom = "连接超时")
        val result = runBlocking { newOrchestrator(dao, executor).runTurn("conv1", null, history, provider, maxLoops = 3) }
        assertEquals(RunStatus.SUCCESS, result.status) // 工具失败不终止循环
        val steps = dao.stepsOf(result.runId)
        assertEquals("failed", steps[1].status)
        assertTrue(steps[1].error!!.contains("连接超时"))
        // 失败注入为 tool 消息（模型可见错误）
        val toolMsg = provider.requests[1].messages.first { it.role == "tool" }
        assertTrue(toolMsg.content.contains("工具执行失败"))
    }

    @Test
    fun loopCapExhaustedTimesOut() {
        val dao = FakeAgentRunDao()
        val provider = AlwaysToolProvider()
        val result = runBlocking { newOrchestrator(dao, RecordingExecutor()).runTurn("conv1", "ag1", history, provider, maxLoops = 2) }
        assertEquals(RunStatus.TIMEOUT, result.status)
        assertEquals(2, result.loops)
        assertTrue(result.error!!.contains("循环上限"))
        assertEquals("timeout", dao.getRun(result.runId)!!.status)
        assertTrue(provider.calls >= 3) // 2 工具轮 + 1 收尾尝试被闸门拦
    }

    @Test
    fun providerFailureMarksRunFailed() {
        val dao = FakeAgentRunDao()
        val provider = QueuedProvider()
        provider.explodeWith = IllegalStateException("网络错误")
        val result = runBlocking { newOrchestrator(dao, RecordingExecutor()).runTurn("conv1", null, history, provider) }
        assertEquals(RunStatus.FAILED, result.status)
        assertTrue(result.error!!.contains("网络错误"))
        assertEquals("failed", dao.getRun(result.runId)!!.status)
        // RUNNING 步骤定格前 run 已转 failed（步骤留在 running——审计可见中断点）
        val steps = dao.stepsOf(result.runId)
        assertEquals(1, steps.size)
        assertEquals("model_call", steps[0].kind)
    }

    @Test
    fun onDeltaThrottledBridgeFires() {
        val dao = FakeAgentRunDao()
        // 多 chunk Provider：clock 每调 +50ms，throttle=100ms → 每 2 chunk 至多 1 次 onDelta
        val multi = object : ModelProvider {
            override val providerId = "multi"
            override fun generate(request: ChatRequest) = "abcdef"
            override fun stream(request: ChatRequest, onChunk: (String, String) -> Unit): StreamResult {
                for (ch in "abcdef") onChunk(ch.toString(), "")
                return StreamResult("abcdef", "", null)
            }
            override fun cancel() {}
        }
        val deltas = mutableListOf<Pair<String, String>>()
        runBlocking {
            newOrchestrator(dao, RecordingExecutor()).runTurn(
                "conv1", null, history, multi,
                onDelta = { c, r -> deltas += c to r },
            )
        }
        assertTrue("节流桥应有增量回调", deltas.isNotEmpty())
        assertTrue("回调数 <= chunk 数（节流生效）", deltas.size <= 6)
        // 最终 drain 兜底：finalContent 完整
        val result = runBlocking { newOrchestrator(dao, RecordingExecutor()).runTurn("conv1", null, history, multi) }
        assertEquals("abcdef", result.finalContent)
    }

    @Test
    fun inputSnapshotRedactedByDefault() {
        val dao = FakeAgentRunDao()
        val provider = QueuedProvider(StreamResult("好", "", null))
        val result = runBlocking { newOrchestrator(dao, RecordingExecutor()).runTurn("conv1", "ag1", history, provider) }
        val run = dao.getRun(result.runId)!!
        // AR-5：默认减敏——内容位为减敏标记，role 结构保留（对齐 W0-05b prompt_builds 政策）
        assertTrue(run.inputJson.contains("\"role\":\"user\""))
        assertTrue(run.inputJson.contains("redacted"))
        assertFalse(run.inputJson.contains("你好"))
    }

    @Test
    fun inputSnapshotFullPreviewWhenDiagnostic() {
        val dao = FakeAgentRunDao()
        val provider = QueuedProvider(StreamResult("好", "", null))
        val orch = AgentLoopOrchestrator(
            runUseCase = AgentRunUseCase(dao),
            toolExecutor = RecordingExecutor(),
            redactSnapshots = false, // 诊断开关承接：保留完整预览
        )
        val result = runBlocking { orch.runTurn("conv1", "ag1", history, provider) }
        val run = dao.getRun(result.runId)!!
        assertTrue(run.inputJson.contains("你好"))  // checkpointer 恢复素材（诊断模式）
        assertTrue(run.inputJson.contains("\"role\":\"user\""))
    }

    @Test
    fun transientSearchRemainsInSameToolTurnButNotRunOrStepPreviewsEvenWithDiagnostics() = runBlocking {
        val dao = FakeAgentRunDao()
        val provider = QueuedProvider(
            StreamResult("", "", null, listOf(ToolCall("c1", "web_search", "{}"))),
            StreamResult("回答", "", null),
        )
        val orch = AgentLoopOrchestrator(
            runUseCase = AgentRunUseCase(dao), toolExecutor = RecordingExecutor(ToolResult("c1", "结果")),
            redactSnapshots = false,
        )
        val request = history.copy(messages = listOf(ChatMessage("user", "search-marker", requestOnly = true)))
        val result = orch.runTurn("conv1", "ag1", request, provider)
        assertEquals(RunStatus.SUCCESS, result.status)
        assertEquals(2, provider.requests.size)
        provider.requests.forEach { call -> assertEquals(1, call.messages.count { "search-marker" in it.content }) }
        val inputs = dao.stepsOf(result.runId).filter { it.kind == "model_call" }.map { it.inputJson }
        assertEquals(2, inputs.size)
        (inputs + dao.getRun(result.runId)!!.inputJson).forEach {
            assertFalse(it.contains("search-marker"))
            assertTrue(it.contains("redacted"))
        }
    }

    @Test
    fun usageAccumulatesAcrossModelCalls() = runBlocking {
        val dao = FakeAgentRunDao()
        val provider = QueuedProvider(
            StreamResult("", "", ai.roleplay.domain.provider.Usage(5, 8, 2, 15),
                listOf(ToolCall("c1", "web_search", "{}"))),
            StreamResult("最终", "", ai.roleplay.domain.provider.Usage(10, 20, 4, 34)),
        )
        val result = runBlocking {
            newOrchestrator(dao, RecordingExecutor(ToolResult("c1", "结果"))).runTurn(
                "conv1", "ag1", history, provider, maxLoops = 3,
            )
        }
        assertEquals(RunStatus.SUCCESS, result.status)
        assertEquals(15, result.usage?.promptTokens)   // 5+10
        assertEquals(28, result.usage?.completionTokens) // 8+20
        assertEquals(6, result.usage?.reasoningTokens)   // 2+4
        assertEquals(49, result.usage?.totalTokens)      // 15+34
    }

    @Test
    fun usageNullWhenProviderSilent() = runBlocking {
        val dao = FakeAgentRunDao()
        val provider = QueuedProvider(StreamResult("好", "", null))
        val result = newOrchestrator(dao, RecordingExecutor()).runTurn("conv1", null, history, provider)
        assertNull("provider 未上报 → usage null（统计回退估算）", result.usage)
    }

    @Test
    fun cancellationMarksCancelledAndRethrows() = runBlocking {
        val dao = FakeAgentRunDao()
        val cancelProvider = object : ModelProvider {
            override val providerId = "cancel"
            override fun generate(request: ChatRequest) = ""
            override fun stream(request: ChatRequest, onChunk: (String, String) -> Unit): StreamResult {
                throw kotlinx.coroutines.CancellationException("已取消")
            }
            override fun cancel() {}
        }
        val orch = AgentLoopOrchestrator(
            runUseCase = AgentRunUseCase(dao),
            toolExecutor = ToolExecutor { ToolResult("x", "y") },
        )
        var rethrown = false
        try {
            orch.runTurn("conv1", null, ChatRequest(emptyList()), cancelProvider)
        } catch (e: kotlinx.coroutines.CancellationException) {
            rethrown = true
        }
        assertTrue("取消异常应原样重抛（上层取消语义不被吞）", rethrown)
        assertEquals("cancelled", dao.runs.values.single().status)
        assertEquals("cancelled", dao.steps.values.single().status) // 在途步骤定格 cancelled
    }

    @Test
    fun toolEventCallbackFiresAndClears() = runBlocking {
        val dao = FakeAgentRunDao()
        val provider = QueuedProvider(
            StreamResult("", "", null, listOf(ToolCall("c1", "web_search", "{}"))),
            StreamResult("最终答案", "", null),
        )
        val events = mutableListOf<String?>()
        newOrchestrator(dao, RecordingExecutor(ToolResult("c1", "结果"))).runTurn(
            "conv1", "ag1", history, provider, onToolEvent = { events += it },
        )
        assertTrue("工具轮状态应含工具名", events.any { it?.contains("web_search") == true })
        assertNull("工具轮结束应 null 清理", events.last())
    }

    @Test
    fun stopDuringSearchCancelsOnlyActiveStep() = runBlocking {
        val dao = FakeAgentRunDao()
        val provider = AlwaysToolProvider()
        val started = kotlinx.coroutines.CompletableDeferred<Unit>()
        val registry = object : ToolRegistry {
            override fun definitions() = emptyList<ai.roleplay.domain.runtime.ToolDefinition>()
            override suspend fun execute(request: ToolCallRequest): ToolResult {
                started.complete(Unit)
                kotlinx.coroutines.awaitCancellation()
            }
        }
        val events = mutableListOf<String?>()
        val orch = AgentLoopOrchestrator(AgentRunUseCase(dao), RecordingExecutor(), registry)
        val job = launch {
            orch.runTurn("conv", "agent", history, provider, onToolEvent = { events += it })
        }
        kotlinx.coroutines.withTimeout(3000) { started.await() }
        job.cancelAndJoin()
        assertEquals(1, provider.calls)
        assertEquals("cancelled", dao.runs.values.single().status)
        assertEquals("success", dao.steps.values.single { it.kind == "model_call" }.status)
        assertEquals("cancelled", dao.steps.values.single { it.kind == "tool_call" }.status)
        assertNull(events.last())
    }

    @Test
    fun failedSearchIsRecordedAndReturnedToModel() = runBlocking {
        val dao = FakeAgentRunDao()
        val provider = QueuedProvider(
            StreamResult("", "", null, listOf(ToolCall("c1", "web_search", "{}"))),
            StreamResult("已知信息不足", "", null),
        )
        val executor = RecordingExecutor(ToolResult("c1", "未配置搜索服务", isError = true))
        val result = newOrchestrator(dao, executor).runTurn("conv", null, history, provider)
        assertEquals(RunStatus.SUCCESS, result.status)
        assertEquals("failed", dao.steps.values.single { it.kind == "tool_call" }.status)
        assertEquals("未配置搜索服务", provider.requests.last().messages.last().content)
    }

    // ---- N-3b-1：引用/绑定登记钩子（specs/04 §3.1） ----

    @Test
    fun toolResourcesRegisteredToCitationsAndBindings() {
        val dao = FakeAgentRunDao()
        val fakeReg = FakeRegistryDao()
        val provider = QueuedProvider(
            StreamResult("", "", null, listOf(ToolCall("c1", "web_search", """{"query":"测试"}"""))),
            StreamResult("完成。", "", null),
        )
        val executor = RecordingExecutor(
            ToolResult(
                "c1", "搜索结果：页面A",
                resourcesJson = """[{"kind":"url","name":"页面A","uri":"https://a.example","snippet":"摘要"}]""",
            ),
        )
        val result = runBlocking {
            AgentLoopOrchestrator(
                runUseCase = AgentRunUseCase(dao, clock = { clock() }, idGen = { idGen() }),
                toolExecutor = executor,
                citationRegistry = CitationRegistry(fakeReg, clock = { clock() }),
                idGen = { idGen() },
                clock = { clock() },
            ).runTurn("conv1", "ag1", history, provider, maxLoops = 3)
        }
        assertEquals(RunStatus.SUCCESS, result.status)
        // 登记断言：citation（派生 id + 会话/run 关联）+ binding（turn{round} refName + payload）
        assertEquals(1, fakeReg.citations.size)
        val cit = fakeReg.citations[0]
        assertEquals("url", cit.kind)
        assertEquals("页面A", cit.name)
        assertEquals("https://a.example", cit.uri)
        assertEquals("conv1", cit.conversationId)
        assertEquals(result.runId, cit.runId)
        assertEquals(1, fakeReg.bindings.size)
        val bind = fakeReg.bindings[0]
        assertEquals("turn1websearch0", bind.refName) // round=toolCallCount（首工具调用=1）
        assertTrue(bind.payloadJson.contains("页面A"))
    }

    @Test
    fun noResourcesJsonNoRegistration() {
        val dao = FakeAgentRunDao()
        val fakeReg = FakeRegistryDao()
        val provider = QueuedProvider(
            StreamResult("", "", null, listOf(ToolCall("c1", "search", """{"q":"x"}"""))),
            StreamResult("好。", "", null),
        )
        val executor = RecordingExecutor(ToolResult("c1", "结果")) // 无 resourcesJson
        val result = runBlocking {
            AgentLoopOrchestrator(
                runUseCase = AgentRunUseCase(dao, clock = { clock() }, idGen = { idGen() }),
                toolExecutor = executor,
                citationRegistry = CitationRegistry(fakeReg, clock = { clock() }),
                idGen = { idGen() },
                clock = { clock() },
            ).runTurn("conv1", "ag1", history, provider, maxLoops = 3)
        }
        assertEquals(RunStatus.SUCCESS, result.status)
        assertTrue("无资源 → 零登记", fakeReg.citations.isEmpty() && fakeReg.bindings.isEmpty())
    }
}
