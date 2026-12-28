package ai.roleplay.data.provider

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** W2：工具协议能力声明——四 Provider 全 true（OpenAI 系/Gemini/Anthropic/Codex 协议均已接线）。 */
class ProviderToolCapabilityTest {

    @Test
    fun allFourProvidersSupportTools() {
        assertTrue(OpenAiCompatProvider("https://x.test", "k").supportsTools)
        assertTrue(GeminiProvider("https://x.test", "k").supportsTools)
        assertTrue(AnthropicProvider("https://x.test", "k").supportsTools)
        assertTrue(CodexResponsesProvider("https://x.test", "k").supportsTools) // W2：Responses 接线完成
    }

    @Test
    fun fakeProviderDefaultsFalse() {
        assertFalse(ai.roleplay.domain.runtime.FakeEventProvider().supportsTools)
    }
}