package ai.roleplay.domain.agent

import ai.roleplay.data.db.entity.ToolServiceEntity
import ai.roleplay.domain.runtime.ToolCallRequest
import ai.roleplay.domain.tools.ImageSearchOutcome
import ai.roleplay.domain.tools.ImageSearchProvider
import ai.roleplay.domain.tools.ImageSearchResult
import ai.roleplay.domain.tools.SearchOutcome
import ai.roleplay.domain.tools.SearchProvider
import ai.roleplay.domain.tools.SearchProviderKind
import ai.roleplay.domain.tools.SearchResult
import ai.roleplay.domain.tools.WebFetchOutcome
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * W2 搜索架构统一版——SearchToolRegistry 多提供方路由/降级/来源透明 + web_fetch（全注入 fake）。
 * 内置搜索引擎解析见 BuiltinSearchTest；阅读器提取见 WebFetchTest。
 */
class SearchToolRegistryTest {

    /** 可编程 fake 提供方（结果/异常/可用性注入）。 */
    private class FakeProvider(
        override val id: String,
        override val label: String = id,
        override val available: Boolean = true,
        private val outcome: SearchOutcome = SearchOutcome.Success(listOf(SearchResult("标题A", "https://u1", "摘要A")), 10),
        private val boom: Exception? = null,
    ) : SearchProvider {
        override val kind = SearchProviderKind.API
        var calls = 0
        override suspend fun search(query: String, maxResults: Int): SearchOutcome {
            calls++
            boom?.let { throw it }
            return outcome
        }
    }

    private val okFetch: suspend (String) -> WebFetchOutcome =
        { url -> WebFetchOutcome.Success(url, "页面标题", "页面正文内容") }

    private fun registry(vararg providers: SearchProvider, fetch: suspend (String) -> WebFetchOutcome = okFetch) =
        SearchToolRegistry(providers.toList(), fetch)

    private fun search(args: String = """{"query":"测试"}""") = ToolCallRequest("c1", "web_search", args)
    private fun fetchCall(args: String = """{"url":"https://example.com"}""") = ToolCallRequest("c2", "web_fetch", args)

    @Test
    fun definitionsDeclareSearchAndFetch() {
        val defs = registry(FakeProvider("p")).definitions()
        assertEquals(2, defs.size)
        assertEquals("web_search", defs[0].name)
        assertEquals("web_fetch", defs[1].name)
        assertTrue(defs[0].parametersJson.contains("query"))
        assertTrue(defs[1].parametersJson.contains("url"))
    }

    @Test
    fun missingQueryIsError() = runBlocking {
        val r = registry(FakeProvider("p")).execute(search("{}"))
        assertTrue(r.isError)
        assertTrue(r.content.contains("query"))
    }

    @Test
    fun noAvailableProviderIsError() = runBlocking {
        val r = registry(FakeProvider("p", available = false)).execute(search())
        assertTrue(r.isError)
        assertTrue(r.content.contains("无可用搜索方式"))
    }

    @Test
    fun successFormatsResultsWithSource() = runBlocking {
        val r = registry(FakeProvider("api", label = "Tavily")).execute(search())
        assertFalse(r.isError)
        assertTrue(r.content.contains("1 条"))
        assertTrue(r.content.contains("标题A"))
        assertTrue(r.content.contains("https://u1"))
        assertTrue("来源透明", r.content.contains("via Tavily"))
    }

    @Test
    fun emptyResultsHandled() = runBlocking {
        val p = FakeProvider("p", outcome = SearchOutcome.Success(emptyList(), 5))
        val r = registry(p).execute(search())
        assertFalse(r.isError)
        assertTrue(r.content.contains("未找到"))
    }

    @Test
    fun apiFailureFallsBackToBuiltin() = runBlocking {
        val api = FakeProvider("api", label = "API服务", outcome = SearchOutcome.Failure("HTTP 500"))
        val builtin = FakeProvider("builtin", label = "内置搜索（尽力而为）")
        val r = registry(api, builtin).execute(search())
        assertFalse("API 失败应降级到内置", r.isError)
        assertTrue(r.content.contains("via 内置搜索"))
        assertEquals(1, api.calls)
        assertEquals(1, builtin.calls)
    }

    @Test
    fun unavailableApiSkippedBuiltinUsed() = runBlocking {
        val api = FakeProvider("api", available = false)
        val builtin = FakeProvider("builtin", label = "内置")
        val r = registry(api, builtin).execute(search())
        assertFalse(r.isError)
        assertEquals(0, api.calls) // 不可用提供方被跳过
        assertEquals(1, builtin.calls)
    }

    @Test
    fun allProvidersFailIsError() = runBlocking {
        val api = FakeProvider("api", label = "API", outcome = SearchOutcome.Failure("HTTP 500"))
        val builtin = FakeProvider("builtin", label = "内置", outcome = SearchOutcome.Failure("被反爬拦截"))
        val r = registry(api, builtin).execute(search())
        assertTrue(r.isError)
        assertTrue(r.content.contains("已尝试 2 种方式"))
        assertTrue(r.content.contains("被反爬拦截"))
    }

    @Test
    fun providerExceptionIsRecordedAndFallsBack() = runBlocking {
        val api = FakeProvider("api", label = "API", boom = IllegalStateException("网络断开"))
        val builtin = FakeProvider("builtin", label = "内置")
        val r = registry(api, builtin).execute(search())
        assertFalse(r.isError) // 异常提供方降级，内置成功
        assertTrue(r.content.contains("via 内置"))
    }

    @Test
    fun cancellationPropagatesNotSwallowed() = runBlocking {
        val reg = registry(FakeProvider("p", boom = CancellationException("已取消")))
        try {
            reg.execute(search())
            fail("CE 必须透传（取消不是工具失败）")
        } catch (e: CancellationException) {
            // 预期路径
        }
    }

    @Test
    fun malformedArgumentsJsonIsError() = runBlocking {
        val r = registry(FakeProvider("p")).execute(search("not-json"))
        assertTrue(r.isError) // runCatching 回落空 query → 缺参数错误
    }

    // ---- web_fetch ----

    @Test
    fun fetchSuccessFormats() = runBlocking {
        val r = registry(FakeProvider("p")).execute(fetchCall())
        assertFalse(r.isError)
        assertTrue(r.content.contains("页面标题"))
        assertTrue(r.content.contains("页面正文内容"))
    }

    @Test
    fun fetchMissingUrlIsError() = runBlocking {
        val r = registry(FakeProvider("p")).execute(fetchCall("{}"))
        assertTrue(r.isError)
        assertTrue(r.content.contains("url"))
    }

    @Test
    fun fetchFailureIsError() = runBlocking {
        val reg = registry(FakeProvider("p")) { _ -> WebFetchOutcome.Failure("HTTP 403") }
        val r = reg.execute(fetchCall())
        assertTrue(r.isError)
        assertTrue(r.content.contains("抓取失败"))
        assertTrue(r.content.contains("HTTP 403"))
    }

    @Test
    fun unknownToolIsError() = runBlocking {
        val r = registry(FakeProvider("p")).execute(ToolCallRequest("c9", "nonexistent", "{}"))
        assertTrue(r.isError)
        assertTrue(r.content.contains("未知工具"))
    }

    // ---- ServiceSearchProvider.resolveService 纯函数（默认服务优先/回落）----

    private fun svc(id: String, enabled: Boolean = true) =
        ToolServiceEntity(id = id, kind = "search", name = "服务$id", enabled = enabled)

    @Test
    fun resolveServicePrefersDefault() {
        val services = listOf(svc("s1"), svc("s2"))
        assertEquals("s2", ServiceSearchProvider.resolveService(services, "s2")!!.id)
    }

    @Test
    fun resolveServiceFallsBackWhenDefaultInvalid() {
        val services = listOf(svc("s1"), svc("s2"))
        assertEquals("s1", ServiceSearchProvider.resolveService(services, "nope")!!.id) // 不存在
        assertEquals("s1", ServiceSearchProvider.resolveService(services, null)!!.id)   // 未配置
    }

    @Test
    fun resolveServiceFallsBackWhenDefaultDisabled() {
        val services = listOf(svc("s1"), svc("s2", enabled = false))
        assertEquals("s1", ServiceSearchProvider.resolveService(services, "s2")!!.id) // 默认已停用 → 回落启用者
    }

    @Test
    fun resolveServiceEmptyListNull() {
        assertNull(ServiceSearchProvider.resolveService(emptyList(), "s1"))
    }

    @Test
    fun serviceProviderAvailableReflectsService() = runBlocking {
        val withService = ServiceSearchProvider(
            serviceProvider = { ToolServiceEntity(id = "s1", kind = "search", name = "我的搜索") },
            apiKeyProvider = { "key" },
            searchRunner = { _, _, _ -> SearchOutcome.Success(listOf(SearchResult("t", "https://u", "s")), 1) },
        )
        assertTrue(withService.available)
        assertEquals("我的搜索", withService.label)
        val noService = ServiceSearchProvider(serviceProvider = { null }, apiKeyProvider = { null }, searchRunner = { _, _, _ -> SearchOutcome.Failure("x") })
        assertFalse(noService.available)
    }

    // ---- N-3b-1：resourcesJson 登记载荷（specs/04 §3.1） ----

    @Test
    fun webSearchSuccessPopulatesResourcesJson() = runBlocking {
        val reg = registry(FakeProvider("p1")) // 默认 outcome=Success([SearchResult("标题A","https://u1","摘要A")])
        val tr = reg.execute(search())
        assertFalse(tr.isError)
        assertNotNull("Success 必带结构化登记载荷", tr.resourcesJson)
        val arr = org.json.JSONArray(tr.resourcesJson!!)
        assertEquals(1, arr.length())
        val item = arr.getJSONObject(0)
        assertEquals("url", item.optString("kind"))
        assertEquals("标题A", item.optString("name"))
        assertEquals("https://u1", item.optString("uri"))
        assertEquals("摘要A", item.optString("snippet"))
    }

    @Test
    fun webSearchEmptyResultsNoResources() = runBlocking {
        val reg = registry(FakeProvider("p1", outcome = SearchOutcome.Success(emptyList(), 0)))
        val tr = reg.execute(search())
        assertFalse(tr.isError)
        assertNull("空结果 → null（非空数组）", tr.resourcesJson)
    }

    // ---- N-3b-2：ref 内嵌（模型可见 ref → 可输出 <cite ref=…> → 渲染侧 lookup 校验闭环） ----

    @Test
    fun webSearchEmbedsRefIdsWhenRunContextPresent() = runBlocking {
        val reg = registry(FakeProvider("p1"))
        val tr = reg.execute(
            ToolCallRequest("c1", "web_search", """{"query":"测试"}""", runId = "run-abcdefgh", stepId = "step-ijklmn"),
        )
        assertFalse(tr.isError)
        // take(8)："step-ijklmn"→"step-ijk"（8 字符）；"run-abcdefgh"→"run-abcd"
        assertTrue("结果应内嵌 ref（与 deriveCitationId 同源）", tr.content.contains("[ref:url-run-abcd-step-ijk-0]"))
    }

    @Test
    fun webSearchNoRefWithoutRunContext() = runBlocking {
        val reg = registry(FakeProvider("p1"))
        val tr = reg.execute(search()) // 无 runId/stepId（手动注入场景）
        assertFalse(tr.isError)
        assertFalse("无 run 上下文 → 不内嵌 ref（不虚构）", tr.content.contains("[ref:"))
    }

    // ---- N-3b-3：image_search 工具路由（specs/04 §3.3） ----

    /** 可编程图片提供方 fake。 */
    private class FakeImageProvider(
        override val id: String = "fake-img",
        override val label: String = "FakeImage",
        override val available: Boolean = true,
        private val outcome: ImageSearchOutcome = ImageSearchOutcome.Success(
            listOf(ImageSearchResult("https://img.example/a.jpg", "https://page.example", "图A", "描述A")), 0,
        ),
        private val boom: Exception? = null,
    ) : ImageSearchProvider {
        var calls = 0
        override suspend fun search(query: String, maxResults: Int): ImageSearchOutcome {
            calls++
            boom?.let { throw it }
            return outcome
        }
    }

    private fun imageRegistry(vararg providers: ImageSearchProvider) =
        SearchToolRegistry(emptyList(), okFetch, imageProviders = providers.toList())

    private fun imageCall(args: String = """{"query":"猫","count":3}""", runId: String? = "run-img123", stepId: String? = "step-img456") =
        ToolCallRequest("i1", "image_search", args, runId = runId, stepId = stepId)

    @Test fun realResourceFormatsMatchOnlyTheirOwnBindingContracts() = runBlocking {
        val tools = SearchToolRegistry(listOf(FakeProvider("p")), okFetch, listOf(FakeImageProvider()))
        for ((index, request) in listOf(search(), imageCall()).withIndex()) {
            val result = tools.execute(request)
            val step = BindingStep(index + 1, request.name, "step$index")
            val projection = step.projectResources(result.resourcesJson!!) as BindingProjection.Ready
            val field = projection.read("${step.refName}[0].name", BindingUse.TEXT) as BindingRead.Text
            assertEquals(if (index == 0) "标题A" else "图A", field.value)
            assertFalse(result.content.contains(step.refName)) // PART 12 ref 不等于 PART 11 声明
            assertFalse(result.content.contains("描述A"))
        }
        assertNull(tools.execute(fetchCall()).resourcesJson)
    }

    @Test
    fun imageSearchSuccessFormatsAndRegisters() = runBlocking {
        val reg = imageRegistry(FakeImageProvider())
        assertTrue("提供方存在才声明工具", reg.definitions().any { it.name == "image_search" })
        val tr = reg.execute(imageCall())
        assertFalse(tr.isError)
        assertTrue(tr.content.contains("图片搜索结果（1 张"))
        assertTrue(tr.content.contains("https://img.example/a.jpg"))
        assertTrue(tr.content.contains("源页：https://page.example"))
        // ref 内嵌（image 派生：run-img123→run-img1，step-img456→step-img）
        assertTrue("ref 内嵌", tr.content.contains("[ref:image-run-img1-step-img-0]"))
        // resourcesJson kind=image（登记钩子 → citations+bindings）
        val arr = org.json.JSONArray(tr.resourcesJson!!)
        assertEquals(1, arr.length())
        val item = arr.getJSONObject(0)
        assertEquals("image", item.optString("kind"))
        assertEquals("https://img.example/a.jpg", item.optString("uri"))
        assertEquals("图A", item.optString("name"))
    }

    @Test
    fun imageSearchFallsBackToNextProvider() = runBlocking {
        val failing = FakeImageProvider(id = "f", label = "Failing", outcome = ImageSearchOutcome.Failure("服务挂了"))
        val ok = FakeImageProvider(id = "o", label = "OkImg")
        val tr = imageRegistry(failing, ok).execute(imageCall())
        assertFalse(tr.isError)
        assertEquals("降级到第二提供方", 1, ok.calls)
        assertTrue(tr.content.contains("via OkImg"))
    }

    @Test
    fun imageSearchProviderExceptionFallsBack() = runBlocking {
        val boom = FakeImageProvider(id = "b", label = "Boom", boom = IllegalStateException("炸了"))
        val ok = FakeImageProvider(id = "o", label = "OkImg")
        val tr = imageRegistry(boom, ok).execute(imageCall())
        assertFalse(tr.isError)
        assertTrue(tr.content.contains("via OkImg"))
    }

    @Test
    fun imageSearchNoProvidersDeclaredOrErrors() = runBlocking {
        val reg = imageRegistry() // 空提供方
        assertFalse("无提供方 → 不声明工具（诚实）", reg.definitions().any { it.name == "image_search" })
        val tr = reg.execute(imageCall())
        assertTrue(tr.isError)
        assertTrue(tr.content.contains("无可用图片搜索方式"))
    }

    @Test
    fun imageSearchMissingQueryErrors() = runBlocking {
        val reg = imageRegistry(FakeImageProvider())
        val tr = reg.execute(imageCall("""{}"""))
        assertTrue(tr.isError)
        assertTrue(tr.content.contains("缺少 query"))
    }

    @Test
    fun imageSearchEmptyResultsHonestMessage() = runBlocking {
        val reg = imageRegistry(FakeImageProvider(outcome = ImageSearchOutcome.Success(emptyList(), 0)))
        val tr = reg.execute(imageCall())
        assertFalse(tr.isError)
        assertTrue(tr.content.contains("未找到相关图片"))
        assertNull("空结果 → resourcesJson null", tr.resourcesJson)
    }

    @Test
    fun imageSearchNoRefWithoutRunContext() = runBlocking {
        val tr = imageRegistry(FakeImageProvider()).execute(imageCall(runId = null, stepId = null))
        assertFalse(tr.isError)
        assertFalse("无 run 上下文 → 不内嵌 ref（不虚构）", tr.content.contains("[ref:"))
    }
}
