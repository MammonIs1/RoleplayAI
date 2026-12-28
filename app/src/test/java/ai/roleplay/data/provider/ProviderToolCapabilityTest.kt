package ai.roleplay.data.provider

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** W2：工具协议能力声明——OpenAiCompat=true（协议已实现）；其余=false（诚实降级，协议接入轮逐个置 true）。 */
class ProviderToolCapabilityTest {

    @Test
    fun openAiCompatSupportsTools() {
        assertTrue(OpenAiCompatProvider("https://x.test", "k").supportsTools)
    }

    @Test
    fun otherProvidersHonestlyFalse() {
        assertFalse(GeminiProvider("https://x.test", "k").supportsTools)
        assertFalse(AnthropicProvider("https://x.test", "k").supportsTools)
        assertFalse(CodexResponsesProvider("https://x.test", "k").supportsTools)
    }

    @Test
    fun fakeProviderDefaultsFalse() {
        assertFalse(ai.roleplay.domain.runtime.FakeEventProvider().supportsTools)
    }
}