package ai.roleplay.domain.agent

import ai.roleplay.data.provider.OpenAiCompatProvider
import ai.roleplay.domain.provider.ChatMessage
import ai.roleplay.domain.provider.ChatRequest
import ai.roleplay.domain.provider.ModelProvider
import ai.roleplay.domain.provider.StreamResult
import ai.roleplay.domain.provider.ToolCall
import ai.roleplay.domain.runtime.RunStatus
import ai.roleplay.domain.runtime.ToolCallRequest
import ai.roleplay.domain.runtime.ToolDefinition
import ai.roleplay.domain.runtime.ToolResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** W2 工具接入：协议序列化（buildRequestBody）+ 编排器协议序列（assistant tool_calls 先于 tool 结果）+ registry 优先。 */
class W2ToolProtocolTest {

    private val provider = OpenAiCompatProvider("https://x.test", "k")

    private companion object {
        val webSearchDef = ToolDefinition(
            "web_search", "联网搜索",
            """{"type":"object","properties":{"query":{"type":"string"}},"required":["query"]}""",
        )
    }

    // ---- buildRequestBody 协议序列化 ----

    @Test
    fun buildRequestBodySerializesToolsParam() {
        val req = ChatRequest(listOf(ChatMessage("user", "hi")), modelConfigId = "m1", tools = listOf(webSearchDef))
        val body = provider.buildRequestBody(req, stream = false)
        val tools = body.getJSONArray("tools")
        assertEquals(1, tools.length())
        assertEquals("function", tools.getJSONObject(0).getString("type"))
        val fn = tools.getJSONObject(0).getJSONObject("function")
        assertEquals("web_search", fn.getString("name"))
        assertEquals("联网搜索", fn.getString("description"))
        assertTrue(fn.getJSONObject("parameters").has("properties"))
    }

    @Test
    fun buildRequestBodyOmitsToolsWhenEmpty() {
        val body = provider.buildRequestBody(ChatRequest(listOf(ChatMessage("user", "hi"))), stream = false)
        assertFalse("纯对话：tools 键省略，行为不变", body.has("tools"))
    }

    @Test
    fun buildRequestBodyAssistantToolCallsPassthrough() {
        val m = ChatMessage(
            "assistant", "",
            toolCallsJson = """[{"id":"c1","type":"function","function":{"name":"web_search","arguments":"{\"q\":1}"}}]""",
        )
        val body = provider.buildRequestBody(ChatRequest(listOf(m)), stream = false)
        val tc = body.getJSONArray("messages").getJSONObject(0).getJSONArray("tool_calls").getJSONObject(0)
        assertEquals("c1", tc.getString("id"))
        assertEquals("web_search", tc.getJSONObject("function").getString("name"))
    }

    @Test
    fun buildRequestBodyToolRoleCarriesToolCallId() {
        val m = ChatMessage("tool", "结果文本", toolCallId = "c1", toolName = "web_search")
        val body = provider.buildRequestBody(ChatRequest(listOf(m)), stream = false)
        val msg = body.getJSONArray("messages").getJSONObject(0)
        assertEquals("tool", msg.getString("role"))
        assertEquals("c1", msg.getString("tool_call_id"))
        assertEquals("结果文本", msg.getString("content"))
    }

    // ---- 编排器协议序列 ----

    /** 队列 Provider：首轮请求工具，次轮终答；记录全部请求。 */
    private class ProtoProvider : ModelProvider {
        override val providerId = "proto"
        val requests = mutableListOf<ChatRequest>()
        private var n = 0
        override fun generate(request: ChatRequest) = ""
        override fun stream(request: ChatRequest, onChunk: (String, String) -> Unit): StreamResult {
            requests += request
            n++
            return if (n == 1) {
                StreamResult("", "", null, listOf(ToolCall("c1", "web_search", """{"q":"x"}""")))
            } else {
                StreamResult("完成", "", null)
            }
        }
        override fun cancel() {}
    }

    private class FakeRegistry : ToolRegistry {
        val executed = mutableListOf<ToolCallRequest>()
        override fun definitions(): List<ToolDefinition> = listOf(webSearchDef)
        override suspend fun execute(request: ToolCallRequest): ToolResult {
            executed += request
            return ToolResult(request.id, "registry-结果")
        }
    }

    @Test
    fun orchestratorProtocolSequenceAndRegistryPrecedence() = runBlocking {
        val dao = FakeAgentRunDao()
        val proto = ProtoProvider()
        val registry = FakeRegistry()
        val legacyCalls = mutableListOf<String>()
        var idSeq = 0 // run/step 各自独立 id（常值会 upsertStep 互覆）
        val orch = AgentLoopOrchestrator(
            runUseCase = AgentRunUseCase(dao, idGen = { "id-${++idSeq}" }),
            toolExecutor = ToolExecutor { tc -> legacyCalls += tc.name; ToolResult(tc.id, "legacy") },
            toolRegistry = registry,
        )
        val result = orch.runTurn("conv1", "ag1", ChatRequest(listOf(ChatMessage("user", "你好"))), proto)
        assertEquals(RunStatus.SUCCESS, result.status)

        // tools 定义随请求声明
        assertEquals(1, proto.requests[0].tools.size)
        assertEquals("web_search", proto.requests[0].tools[0].name)

        // 第二次请求 messages 协议序列：user → assistant(tool_calls) → tool(c1)
        val msgs = proto.requests[1].messages
        assertEquals(3, msgs.size)
        assertEquals("user", msgs[0].role)
        assertEquals("assistant", msgs[1].role)
        assertNotNull(msgs[1].toolCallsJson)
        assertTrue(msgs[1].toolCallsJson!!.contains("\"c1\""))
        assertTrue(msgs[1].toolCallsJson!!.contains("web_search"))
        assertEquals("tool", msgs[2].role)
        assertEquals("c1", msgs[2].toolCallId)
        assertEquals("registry-结果", msgs[2].content) // registry 优先于 legacy executor

        // registry 收到执行请求且带 runId/stepId 关联；legacy 未被调用
        assertEquals(1, registry.executed.size)
        assertEquals("web_search", registry.executed[0].name)
        assertEquals("id-1", registry.executed[0].runId)
        assertNotNull(registry.executed[0].stepId)
        assertTrue(legacyCalls.isEmpty())

        // 步骤审计：model_call → tool_call → model_call
        assertEquals(
            listOf("model_call", "tool_call", "model_call"),
            dao.stepsOf(result.runId).map { it.kind },
        )
    }
}