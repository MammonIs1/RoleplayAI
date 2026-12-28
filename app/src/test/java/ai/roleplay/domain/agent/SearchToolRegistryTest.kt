package ai.roleplay.domain.agent

import ai.roleplay.data.db.entity.ToolServiceEntity
import ai.roleplay.domain.agent.SearchToolRegistry
import ai.roleplay.domain.runtime.ToolCallRequest
import ai.roleplay.domain.tools.SearchOutcome
import ai.roleplay.domain.tools.SearchResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** W2 首个真实工具：SearchToolRegistry——参数解析/服务缺失/成功格式化/失败与异常（全注入 fake）。 */
class SearchToolRegistryTest {

    private fun service() = ToolServiceEntity("s1", "search", "测试搜索")

    private fun registry(
        service: ToolServiceEntity? = service(),
        outcome: SearchOutcome = SearchOutcome.Success(listOf(SearchResult("标题A", "https://u1", "摘要A")), 10),
        boom: Exception? = null,
    ) = SearchToolRegistry(
        serviceProvider = { service },
        apiKeyProvider = { "key" },
        searchRunner = { _, _, _ -> boom?.let { throw it }; outcome },
    )

    private fun call(args: String = """{"query":"测试"}""") = ToolCallRequest("c1", "web_search", args)

    @Test
    fun definitionsDeclareWebSearch() {
        val defs = registry().definitions()
        assertEquals(1, defs.size)
        assertEquals("web_search", defs[0].name)
        assertTrue(defs[0].parametersJson.contains("query"))
    }

    @Test
    fun missingQueryIsError() = runBlocking {
        val r = registry().execute(call("{}"))
        assertTrue(r.isError)
        assertTrue(r.content.contains("query"))
    }

    @Test
    fun noServiceIsError() = runBlocking {
        val r = registry(service = null).execute(call())
        assertTrue(r.isError)
        assertTrue(r.content.contains("未配置"))
    }

    @Test
    fun successFormatsResults() = runBlocking {
        val r = registry().execute(call())
        assertFalse(r.isError)
        assertTrue(r.content.contains("1 条"))
        assertTrue(r.content.contains("标题A"))
        assertTrue(r.content.contains("https://u1"))
        assertTrue(r.content.contains("摘要A"))
    }

    @Test
    fun emptyResultsHandled() = runBlocking {
        val r = registry(outcome = SearchOutcome.Success(emptyList(), 5)).execute(call())
        assertFalse(r.isError)
        assertTrue(r.content.contains("未找到"))
    }

    @Test
    fun failureMarksError() = runBlocking {
        val r = registry(outcome = SearchOutcome.Failure("HTTP 500")).execute(call())
        assertTrue(r.isError)
        assertTrue(r.content.contains("搜索失败"))
        assertTrue(r.content.contains("HTTP 500"))
    }

    @Test
    fun runnerExceptionIsError() = runBlocking {
        val r = registry(boom = IllegalStateException("网络断开")).execute(call())
        assertTrue(r.isError)
        assertTrue(r.content.contains("搜索执行异常"))
        assertTrue(r.content.contains("网络断开"))
    }

    @Test
    fun cancellationPropagatesNotSwallowed() = runBlocking {
        val reg = SearchToolRegistry(
            serviceProvider = { service() },
            apiKeyProvider = { "key" },
            searchRunner = { _, _, _ -> throw CancellationException("已取消") },
        )
        try {
            reg.execute(call())
            fail("CE 必须透传（取消不是工具失败）")
        } catch (e: CancellationException) {
            // 预期路径
        }
    }

    @Test
    fun malformedArgumentsJsonIsError() = runBlocking {
        val r = registry().execute(call("not-json"))
        assertTrue(r.isError) // runCatching 回落空 query → 缺参数错误
    }

    // ---- W2：resolveService 纯函数（默认服务优先/回落）----

    private fun svc(id: String, enabled: Boolean = true) =
        ToolServiceEntity(id = id, kind = "search", name = "服务$id", enabled = enabled)

    @Test
    fun resolveServicePrefersDefault() {
        val services = listOf(svc("s1"), svc("s2"))
        assertEquals("s2", SearchToolRegistry.resolveService(services, "s2")!!.id)
    }

    @Test
    fun resolveServiceFallsBackWhenDefaultInvalid() {
        val services = listOf(svc("s1"), svc("s2"))
        assertEquals("s1", SearchToolRegistry.resolveService(services, "nope")!!.id) // 不存在
        assertEquals("s1", SearchToolRegistry.resolveService(services, null)!!.id)   // 未配置
    }

    @Test
    fun resolveServiceFallsBackWhenDefaultDisabled() {
        val services = listOf(svc("s1"), svc("s2", enabled = false))
        assertEquals("s1", SearchToolRegistry.resolveService(services, "s2")!!.id) // 默认已停用 → 回落启用者
    }

    @Test
    fun resolveServiceEmptyListNull() {
        assertNull(SearchToolRegistry.resolveService(emptyList(), "s1"))
    }
}
