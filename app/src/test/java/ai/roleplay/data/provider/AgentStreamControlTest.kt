package ai.roleplay.data.provider

import ai.roleplay.domain.agent.AgentLoopOrchestrator
import ai.roleplay.domain.agent.AgentRunUseCase
import ai.roleplay.domain.agent.FakeAgentRunDao
import ai.roleplay.domain.agent.LoopResult
import ai.roleplay.domain.agent.ToolExecutor
import ai.roleplay.domain.provider.ChatMessage
import ai.roleplay.domain.provider.ChatRequest
import ai.roleplay.domain.provider.ModelProvider
import ai.roleplay.domain.runtime.RunStatus
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.asResponseBody
import okio.Buffer
import okio.ForwardingSource
import okio.buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/** 用 OkHttp 应用拦截器提供 SSE，完整走四家生产解析器。无网络、无真实模型。 */
class AgentStreamControlTest {
    private val url = "https://unit.test"
    private val request = ChatRequest(listOf(ChatMessage("user", "test")), "model")

    private fun stopInStream(
        events: List<String>, expected: String, provider: (OkHttpClient) -> ModelProvider,
    ) = runBlocking {
        val db = FakeAgentRunDao()
        val loop = AgentLoopOrchestrator(AgentRunUseCase(db), ToolExecutor { error("不应调用") })
        var attempts = 0
        var interrupted: LoopResult? = null
        val job = launch {
            val client = OkHttpClient.Builder().addInterceptor { chain ->
                attempts++
                val bytes = Buffer().apply { events.forEach { writeUtf8("data: $it\n\n") } }
                val source = object : ForwardingSource(bytes) {
                    override fun read(sink: Buffer, byteCount: Long): Long {
                        if (!bytes.exhausted()) return super.read(sink, byteCount)
                        cancel()
                        throw IOException("stream closed")
                    }
                }
                Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("ok")
                    .body(source.buffer().asResponseBody()).build()
            }.build()
            loop.runTurn("c", "agent", request, provider(client), onInterrupted = { interrupted = it })
            error("停止未透传")
        }
        job.join()
        assertTrue(job.isCancelled)
        assertEquals(1, attempts)
        assertEquals(RunStatus.CANCELLED, interrupted?.status)
        assertEquals(expected, interrupted?.finalContent)
        assertEquals("", interrupted?.finalReasoning)
        assertNull(interrupted?.error)
        assertEquals("cancelled", db.steps.values.single().status)
    }

    @Test fun openAiPartialArgumentsDisqualifyTextBeforeAggregation() = stopInStream(listOf(
        """{"choices":[{"delta":{"content":"前导"}}]}""",
        """{"choices":[{"delta":{"tool_calls":[{"index":0,"function":{"arguments":"{"}}]}}]}""",
    ), "") { OpenAiCompatProvider(url, "offline", it) }

    @Test fun codexItemStartDisqualifiesTextBeforeCompleted() = stopInStream(listOf(
        """{"type":"response.output_text.delta","delta":"前导"}""",
        """{"type":"response.output_item.added","item":{"type":"function_call"}}""",
    ), "") { CodexResponsesProvider(url, "offline", it) }

    @Test fun anthropicToolStartDisqualifiesText() = stopInStream(listOf(
        """{"type":"content_block_delta","delta":{"type":"text_delta","text":"前导"}}""",
        """{"type":"content_block_start","index":1,"content_block":{"type":"tool_use","id":"c","name":"f"}}""",
    ), "") { AnthropicProvider(url, "offline", it) }

    @Test fun geminiFunctionAndTextInSameEventAreNotAnAnswer() = stopInStream(listOf(
        """{"candidates":[{"content":{"parts":[{"text":"前导"},{"functionCall":{"name":"f","args":{}}}]}}]}""",
    ), "") { GeminiProvider(url, "offline", it) }

    @Test fun geminiThoughtDoesNotBecomeContent() = stopInStream(listOf(
        """{"candidates":[{"content":{"parts":[{"text":"思考","thought":true},{"text":"正文"}]}}]}""",
    ), "正文") { GeminiProvider(url, "offline", it) }

    @Test fun cancellationBeforeFirstTextPreventsConfiguredRetries() {
        stopInStream(emptyList(), "") { GeminiProvider(url, "offline", it, maxRetries = 1) }
        stopInStream(emptyList(), "") { AnthropicProvider(url, "offline", it, maxRetries = 1) }
        stopInStream(emptyList(), "") { OpenAiCompatProvider(url, "offline", it, maxRetries = 1) }
        stopInStream(emptyList(), "") { CodexResponsesProvider(url, "offline", it, maxRetries = 1) }
    }
}
