package ai.roleplay.domain.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** T-CONFARCH D1：参数优先级解析测试。 */
class ParamResolverTest {

    @Test
    fun priorityOrderModelLowestRequestHighest() {
        val out = ParamResolver.assemble(
            ParamResolver.Inputs(
                modelParams = mapOf("temperature" to 1.0, "top_p" to 0.9, "max_tokens" to 100),
                appDefaults = mapOf("temperature" to 0.8),
                characterGenParams = mapOf("temperature" to 0.7, "repeat_penalty" to 1.1),
                conversationOverrides = mapOf("temperature" to 0.5),
                requestOverride = mapOf("temperature" to 0.3),
            )
        )
        assertEquals("请求覆盖最高", 0.3, out["temperature"])
        assertEquals("低优先级键保留", 0.9, out["top_p"])
        assertEquals(100, out["max_tokens"])
        assertEquals("角色独有键保留", 1.1, out["repeat_penalty"])
    }

    @Test
    fun conversationBeatsCharacter_D1Fix() {
        // D1 核心修复：会话 temperature 必须压过角色 genParams（旧代码相反）
        val out = ParamResolver.assemble(
            ParamResolver.Inputs(
                modelParams = mapOf("temperature" to 1.0),
                characterGenParams = mapOf("temperature" to 0.2),
                conversationOverrides = mapOf("temperature" to 0.9),
            )
        )
        assertEquals(0.9, out["temperature"])
    }

    @Test
    fun nullValuesSkippedNotRemoving() {
        val out = ParamResolver.assemble(
            ParamResolver.Inputs(
                modelParams = mapOf("temperature" to 1.0, "seed" to 42),
                conversationOverrides = emptyMap(), // temperature=null 时调用方传空 map
            )
        )
        assertEquals("null 覆盖不删除模型参数", 1.0, out["temperature"])
        assertEquals(42, out["seed"])
    }

    @Test
    fun reasoningKeysAppendedLast() {
        val out = ParamResolver.assemble(
            ParamResolver.Inputs(
                modelParams = mapOf("reasoning_effort" to "low"),
                reasoningParam = "reasoning_effort",
                reasoningLevel = "high",
            )
        )
        assertEquals("high", out["reasoning_level"])
        assertEquals("reasoning_effort", out["reasoning_param"])
    }

    @Test
    fun fromJsonFiltersNulls() {
        val map = ParamResolver.fromJson("""{"a":1,"b":null,"c":"x"}""")
        assertEquals(1, map["a"])
        assertFalse("null 值被过滤", map.containsKey("b"))
        assertEquals("x", map["c"])
        assertEquals(emptyMap<String, Any?>(), ParamResolver.fromJson(null))
        assertEquals(emptyMap<String, Any?>(), ParamResolver.fromJson("not json"))
    }

    @Test
    fun conversationTemperatureHelper() {
        assertEquals(emptyMap<String, Any?>(), ParamResolver.conversationTemperature(null))
        assertEquals(mapOf("temperature" to 0.5), ParamResolver.conversationTemperature(0.5))
    }
}