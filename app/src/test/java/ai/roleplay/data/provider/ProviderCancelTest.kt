package ai.roleplay.data.provider

import ai.roleplay.domain.provider.ModelProvider
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicReference

/**
 * W0-12：Provider 取消语义专测——cancel() 取消在途 Call 并清空引用
 * （stopGeneration / VM onCleared 桥接的底层保证）；连接池复用结构性验证。
 *
 * 用真实 OkHttp Call（newCall 不联网即可创建/取消），不 fake 接口——
 * 本环境 okhttp jar 缺 okhttp3.Timeout 类，fake 实现无法编译（真实 Call 签名内部消化）。
 */
class ProviderCancelTest {

    private val client = OkHttpClient()

    private fun newCall(): Call =
        client.newCall(Request.Builder().url("https://example.test/v1/x").build())

    private fun refOf(p: ModelProvider): AtomicReference<Call?> = when (p) {
        is OpenAiCompatProvider -> p.activeCall
        is GeminiProvider -> p.activeCall
        is AnthropicProvider -> p.activeCall
        is CodexResponsesProvider -> p.activeCall
        else -> throw AssertionError("未覆盖的 Provider：${p.javaClass.simpleName}")
    }

    private fun allProviders(): List<Pair<String, ModelProvider>> = listOf(
        "OpenAiCompat" to OpenAiCompatProvider("https://x.test", "k"),
        "Gemini" to GeminiProvider("https://x.test", "k"),
        "Anthropic" to AnthropicProvider("https://x.test", "k"),
        "Codex" to CodexResponsesProvider("https://x.test", "k"),
    )

    @Test
    fun cancelActiveCallAndClearReference() {
        allProviders().forEach { (label, p) ->
            val call = newCall()
            refOf(p).set(call)
            p.cancel()
            assertTrue("$label：cancel() 应取消在途 Call", call.isCanceled())
            assertNull("$label：取消后 activeCall 应清空", refOf(p).get())
        }
    }

    @Test
    fun cancelWithoutActiveCallIsNoOp() {
        allProviders().forEach { (label, p) -> p.cancel() } // 不崩即通过
    }

    @Test
    fun doubleCancelIsIdempotent() {
        val p = AnthropicProvider("https://x.test", "k")
        val call = newCall()
        refOf(p).set(call)
        p.cancel()
        p.cancel() // 二次取消 = no-op
        assertTrue(call.isCanceled())
        assertNull(refOf(p).get())
    }

    @Test
    fun connectionPoolIsSharedAcrossDefaultClients() {
        // W0-12「连接池复用」结构性验证：defaultClient 派生自同一 baseClient（newBuilder 共享 pool/dispatcher）
        val a = OpenAiCompatProvider.defaultClient()
        val b = OpenAiCompatProvider.defaultClient()
        assertSame("派生 client 应共享同一 ConnectionPool", a.connectionPool, b.connectionPool)
        assertSame("派生 client 应共享同一 Dispatcher", a.dispatcher, b.dispatcher)
    }
}