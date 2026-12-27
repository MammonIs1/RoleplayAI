package ai.roleplay.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

/** 厂商名称与模型名美化（用户可见文案，必须正确）。 */
class ModelVendorTest {

    @Test
    fun vendorNamesRenderProperly() {
        assertEquals("DeepSeek", ModelVendor.vendorName("deepseek"))
        assertEquals("MiniMax", ModelVendor.vendorName("minimax"))
        assertEquals("OpenAI", ModelVendor.vendorName("openai"))
        assertEquals("MoonshotAI", ModelVendor.vendorName("moonshotai"))
        assertEquals("Z.ai", ModelVendor.vendorName("z-ai"))
        assertEquals("NVIDIA", ModelVendor.vendorName("nvidia"))
        assertEquals("Meta Llama", ModelVendor.vendorName("meta-llama"))
        assertEquals("其他", ModelVendor.vendorName("其他"))
        // 未知前缀首字母大写
        assertEquals("Somegw", ModelVendor.vendorName("somegw"))
    }

    @Test
    fun prettyNamesFromIdentifiers() {
        assertEquals("MiniMax M3.1 Flash", ModelVendor.pretty("minimax-m3.1-flash"))
        assertEquals("DeepSeek Chat", ModelVendor.pretty("deepseek-chat"))
        assertEquals("DeepSeek R1", ModelVendor.pretty("deepseek-ai/deepseek-r1"))
        assertEquals("GPT 4o Mini", ModelVendor.pretty("openai/gpt-4o-mini"))
        assertEquals("QwQ 32b", ModelVendor.pretty("qwen/qwq-32b"))
        assertEquals("Kimi K2 Thinking", ModelVendor.pretty("kimi-k2-thinking"))
        assertEquals("o4 Mini", ModelVendor.pretty("o4-mini"))
    }

    @Test
    fun displayTitlePrefersCustomName() {
        assertEquals("我的自定义名", ModelVendor.displayTitle("我的自定义名", "deepseek-chat"))
        assertEquals("DeepSeek Chat", ModelVendor.displayTitle(null, "deepseek-chat"))
        // name == model（拉取保存的默认值）→ 美化
        assertEquals("DeepSeek Chat", ModelVendor.displayTitle("deepseek-chat", "deepseek-chat"))
    }

    @Test
    fun cleanIdStripsVendorPrefix() {
        assertEquals("deepseek-r1", ModelVendor.cleanId("deepseek-ai/deepseek-r1"))
        assertEquals("deepseek-chat", ModelVendor.cleanId("deepseek-chat"))
    }

    @Test
    fun newVendorNames() {
        assertEquals("ModelScope", ModelVendor.vendorName("modelscope"))
        assertEquals("xAI", ModelVendor.vendorName("x.ai"))
        assertEquals("Groq", ModelVendor.vendorName("groq"))
        assertEquals("vLLM", ModelVendor.vendorName("vllm"))
    }

    @Test
    fun effortLevelsIncludeXhighAndMax() {
        val levels = ai.roleplay.data.provider.ReasoningSpecs.detect("o4-mini").levels
        assertEquals(listOf("low", "medium", "high", "xhigh", "max"), levels)
    }
}