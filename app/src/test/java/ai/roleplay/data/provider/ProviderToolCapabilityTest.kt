package ai.roleplay.data.provider

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** W2：工具协议能力声明——OpenAiCompat/Gemini/Anthropic=true（协议已实现）；Codex=false（诚实降级，Responses 接线轮置 true）。 */
class ProviderToolCapabilityTest {

    @Test
    fun openAiCompatGeminiAnthropicSupportTools() {
        assertTrue(OpenAiCompatProvider("https://x.test", "k").supportsTools)
        assertTrue(GeminiProvider("https://x.test", "k").supportsTools)
        assertTrue(AnthropicProvider("https://x.test", "k").supportsTools) // W2：Anthropic 协议已接
    }

    @Test
    fun codexHonestlyFalse() {
        assertFalse(CodexResponsesProvider("https://x.test", "k").supportsTools) // Responses API 工具接线轮再置 true
    }

    @Test
    fun fakeProviderDefaultsFalse() {
        assertFalse(ai.roleplay.domain.runtime.FakeEventProvider().supportsTools)
    }
}