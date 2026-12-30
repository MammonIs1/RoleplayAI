package ai.roleplay.domain.agent

import ai.roleplay.domain.runtime.ToolCallRequest
import ai.roleplay.domain.runtime.ToolDefinition
import ai.roleplay.domain.runtime.ToolResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * AR-27a 工具契约测试（specs/07 §3.1，D-AR27-1）：声明集过滤+执行拒绝+声明解析诚实性。
 */
class ContractToolRegistryTest {

    private val full = object : ToolRegistry {
        override fun definitions(): List<ToolDefinition> = listOf(
            ToolDefinition("web_search", "s", "{}"),
            ToolDefinition("web_fetch", "f", "{}"),
            ToolDefinition("image_search", "i", "{}"),
        )
        override suspend fun execute(request: ToolCallRequest): ToolResult =
            ToolResult(request.id, "executed:${request.name}")
    }

    @Test
    fun definitionsFilteredToDeclared() {
        val contract = ContractToolRegistry(full, setOf("web_search"))
        assertEquals(listOf("web_search"), contract.definitions().map { it.name })
        // 超声明工具不暴露（Astra①：原裸 registry 全量暴露）
        val multi = ContractToolRegistry(full, setOf("web_search", "image_search"))
        assertEquals(setOf("web_search", "image_search"), multi.definitions().map { it.name }.toSet())
    }

    @Test
    fun undeclaredExecutionRejected() {
        val contract = ContractToolRegistry(full, setOf("web_search"))
        val res = runBlocking { contract.execute(ToolCallRequest("c1", "web_fetch", "{}")) }
        assertTrue("未声明工具执行须拒绝（防御纵深）", res.isError)
        assertTrue(res.content.contains("未在 Agent 契约中声明"))
        // 声明内工具正常执行
        val ok = runBlocking { contract.execute(ToolCallRequest("c2", "web_search", "{}")) }
        assertEquals("executed:web_search", ok.content)
    }

    @Test
    fun declaredFromParsesHonestly() {
        assertEquals(setOf("web_search"), ContractToolRegistry.declaredFrom("""["web_search"]"""))
        assertEquals(setOf("web_search", "image_search"), ContractToolRegistry.declaredFrom("""["web_search","image_search"]"""))
        assertEquals(emptySet<String>(), ContractToolRegistry.declaredFrom("[]"))
        assertEquals(emptySet<String>(), ContractToolRegistry.declaredFrom(null))
        assertEquals("解析失败=空集（不假装）", emptySet<String>(), ContractToolRegistry.declaredFrom("not-json"))
        assertEquals(emptySet<String>(), ContractToolRegistry.declaredFrom("""{"web_search":true}""")) // 非数组=空集
    }
}