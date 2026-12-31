# 研究附录：本地工具回填与四种请求体的合成探针

仅用于复核 [08 报告](08-wire.md) 的局部结论。**这是重现实验，不是修复，也不是新增的项目测试或生产代码。** 仅在 `4e2baa5` 的新临时 `git archive` 副本里补上 SDK 路径；将下面唯一的 Kotlin 代码块原样保存为该副本的 `app/src/test/java/ai/roleplay/domain/agent/Review07WireTest.kt`。在已具备离线依赖的环境执行：

```sh
./gradlew --offline --no-build-cache :app:testDebugUnitTest \
  --tests 'ai.roleplay.domain.agent.Review07WireTest'
```

只调用四个真实请求体构造器；模型回复、搜索、存储均为合成替身。传入的是保留测试域名与虚构文本，不连接服务，不接触设备、用户配置或真实库。断言旧行为存在是为了固定对照样本；修复后应反转相应断言。不从 XML 总数推断服务兼容性。

```kotlin
package ai.roleplay.domain.agent

import ai.roleplay.data.db.dao.RegistryDao
import ai.roleplay.data.db.entity.BindingEntity
import ai.roleplay.data.db.entity.CitationEntity
import ai.roleplay.data.provider.*
import ai.roleplay.domain.provider.*
import ai.roleplay.domain.runtime.RunStatus
import ai.roleplay.domain.runtime.ToolCallRequest
import ai.roleplay.domain.tools.*
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Test

class Review07WireTest {
    private val url = "https://offline.test"
    private val oa = OpenAiCompatProvider(url, "unused")
    private val an = AnthropicProvider(url, "unused")
    private val ge = GeminiProvider(url, "unused")
    private val co = CodexResponsesProvider(url, "unused")
    private val args = """{"query":"q"}"""
    private fun web(snips: List<String>? = null) = object : SearchProvider {
        override val id = "W"
        override val label = "W"
        override val kind = SearchProviderKind.API
        override val available = true
        override suspend fun search(query: String, maxResults: Int) = SearchOutcome.Success(
            (snips ?: listOf("潮表 $query \"引号\"\n\\路径 🌊")).mapIndexed { i, s ->
                SearchResult("T$i", "$url/$i", s)
            }, 0)
    }
    private fun registry(snips: List<String>? = null) = SearchToolRegistry(
        listOf(web(snips)), { error("no fetch") }, listOf(object : ImageSearchProvider {
            override val id = "I"
            override val label = "I"
            override val available = true
            override suspend fun search(query: String, maxResults: Int) = ImageSearchOutcome.Success(
                listOf(ImageSearchResult("$url/img", "$url/page", "图片", "未回填描述")), 0)
        }))
    private class Local(private val calls: List<ToolCall>) : ModelProvider {
        override val providerId = "local"
        val captured = mutableListOf<ChatRequest>()
        override fun generate(request: ChatRequest) = error("no generate")
        override fun cancel() {}
        override fun stream(request: ChatRequest, onChunk: (String, String) -> Unit): StreamResult {
            captured += request
            return if (captured.size == 1) StreamResult("", "", null, calls)
                   else StreamResult("完成", "", null)
        }
    }
    private val calls = listOf(ToolCall("c1", "web_search", "{}"),
        ToolCall("c2", "web_search", args), ToolCall("c3", "web_search", """{"query":"r"}"""),
        ToolCall("c4", "image_search", args))
    private suspend fun turn(
        batch: List<ToolCall> = calls, dao: RegistryDao = FakeRegistryDao(),
        runs: FakeAgentRunDao = FakeAgentRunDao(), tools: ToolRegistry = registry(),
    ): Pair<LoopResult, ChatRequest> {
        var seq = 0
        val local = Local(batch)
        val loop = AgentLoopOrchestrator(AgentRunUseCase(runs, idGen = { "id-${++seq}" }),
            ToolExecutor { error("no legacy") }, ContractToolRegistry(tools, setOf("web_search", "image_search")),
            CitationRegistry(dao))
        val out = loop.runTurn("c", "ag", ChatRequest(listOf(ChatMessage("user", "问")), "m"), local)
        check(out.status == RunStatus.SUCCESS && out.loops == 1 && local.captured.size == 2)
        return out to local.captured.last()
    }
    private fun roundtrip(body: JSONObject) = JSONObject(body.toString().toByteArray().decodeToString())

    @Test fun sameBatchFourBodies() = runBlocking {
        val (out, r) = turn()
        check(out.bindingSteps.map { it.ordinal } == listOf(2, 3, 4))
        val text = r.messages.drop(2).map { it.content }
        check(text.size == 4 && "缺少 query" in text[0] && "潮表 q" in text[1] && "潮表 r" in text[2])
        check("未回填描述" !in text[3] && "$url/page" in text[3])
        val oaBody = roundtrip(oa.buildRequestBody(r, true)).getJSONArray("messages")
        val anBody = roundtrip(an.buildRequestBody(r, true)).getJSONArray("messages")
        val geBody = roundtrip(ge.buildRequestBody(r)).getJSONArray("contents")
        val coBody = roundtrip(co.buildRequestBody(r, true)).getJSONArray("input")
        for ((i, call) in calls.withIndex()) {
            val o = oaBody.getJSONObject(2 + i)
            check(o.getString("role") == "tool" && o.getString("tool_call_id") == call.id)
            check(oaBody.getJSONObject(1).getJSONArray("tool_calls").getJSONObject(i).getString("id") == call.id)
            val a = anBody.getJSONObject(2 + i).getJSONArray("content").getJSONObject(0)
            check(a.getString("type") == "tool_result" && a.getString("tool_use_id") == call.id && !a.has("is_error"))
            check(anBody.getJSONObject(1).getJSONArray("content").getJSONObject(i).getString("id") == call.id)
            val g = geBody.getJSONObject(2 + i).getJSONArray("parts").getJSONObject(0).getJSONObject("functionResponse")
            check(g.getString("name") == call.name && !g.has("id"))
            val f = geBody.getJSONObject(1).getJSONArray("parts").getJSONObject(i).getJSONObject("functionCall")
            check(f.getString("name") == call.name && !f.has("id"))
            val c = coBody.getJSONObject(1 + calls.size + i)
            check(c.getString("type") == "function_call_output" && c.getString("call_id") == call.id)
            check(coBody.getJSONObject(1 + i).getString("call_id") == call.id)
            check(listOf(o.getString("content"), a.getString("content"), g.getJSONObject("response").getString("content"),
                c.getString("output")).all { it == text[i] })
        }
    }

    @Test fun codexRawInputsHavePriority() = runBlocking {
        val (_, r) = turn()
        val special = r.copy(params = mapOf("input_items" to JSONArray(), "tools" to JSONArray()))
        val b = roundtrip(co.buildRequestBody(special, true))
        check(r.messages.size == 6 && r.tools.size == 2)
        check(b.getJSONArray("input").length() == 0 && b.getJSONArray("tools").length() == 0)
    }

    @Test fun twoIndependentRegistrations() = runBlocking {
        for (failBinding in listOf(true, false)) {
            val fake = FakeRegistryDao()
            val dao = object : RegistryDao by fake {
                override fun upsertBinding(entity: BindingEntity) {
                    if (failBinding) error("binding") else fake.upsertBinding(entity)
                }
                override fun upsertCitation(entity: CitationEntity) {
                    if (!failBinding) error("citation") else fake.upsertCitation(entity)
                }
            }
            val (out, req) = turn(listOf(calls[1]), dao)
            check("[ref:" in req.messages.last().content)
            check(out.bindingSteps.isEmpty() == failBinding && fake.citations.isNotEmpty() == failBinding)
        }
    }

    @Test fun eightThousandSurrogateBoundary() = runBlocking {
        val call = ToolCallRequest("c", "web_search", args, runId = "r", stepId = "s")
        suspend fun result(second: String) = registry(listOf("a".repeat(4000), second, "END-UNSENT")).execute(call)
        val start = result("SECOND").content.indexOf("SECOND")
        check(start in 4000..4500)
        val r = result("b".repeat(7999 - start) + "🌊")
        check(r.content.length == 8000 && r.content.last().isHighSurrogate() && "END-UNSENT" !in r.content)
        val step = BindingStep(1, "web_search", "s")
        val p = step.projectResources(r.resourcesJson!!) as BindingProjection.Ready
        check((p.read("${step.refName}[2].snippet", BindingUse.TEXT) as BindingRead.Text).value == "END-UNSENT")
        val request = ChatRequest(listOf(ChatMessage("tool", r.content, toolName = "web_search", toolCallId = "c")))
        val s = roundtrip(oa.buildRequestBody(request, true)).getJSONArray("messages").getJSONObject(0).getString("content")
        check(s != r.content)
        println("start=$start length=${r.content.length} endAfterUtf8=${s.last().code}")
    }

    @Test fun oneRoundIsNotOneBudget() = runBlocking {
        val (out, r) = turn(List(3) { calls[1].copy(id = "w$it") }, tools = registry(List(3) { "潮".repeat(4000) }))
        val results = r.messages.drop(2)
        check(out.toolCallCount == 3 && out.bindingSteps.size == 3)
        check(results.sumOf { it.content.length } == 24000)
        val sizes = listOf(oa.buildRequestBody(r, true), an.buildRequestBody(r, true), ge.buildRequestBody(r),
            co.buildRequestBody(r, true)).map { it.toString().toByteArray().size }
        check(sizes.all { it > 70000 })
        println("wire OA AN GE CO = $sizes")
    }

    @Test fun receiptOverflowIsNotAnExecutionCap() = runBlocking {
        val (out, r) = turn(List(66) { calls[1].copy(id = "t$it") })
        check(out.toolCallCount == 66 && r.messages.size == 68 && out.bindingSteps.size == 65)
        check(BindingReceipt("c", "m", "v", "ag", null, out.runId, out.loops, out.bindingSteps).encode() == null)
    }

    @Test fun redactionIsNotUniform() = runBlocking {
        val runs = FakeAgentRunDao()
        val (out, _) = turn(listOf(calls[1]), runs = runs)
        val steps = runs.stepsOf(out.runId)
        val tool = steps.single { it.kind == "tool_call" }
        check(tool.inputJson == args && tool.outputJson.orEmpty().contains("潮表 q"))
        check(steps.filter { it.kind == "model_call" }.all { "潮表 q" !in it.inputJson.orEmpty() })
    }
}
```
