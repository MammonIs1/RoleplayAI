package ai.roleplay.domain.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * N-3b-1 · 引用/绑定登记 use case 测试（specs/04 §3.1/3.2）——
 * 登记钩子（citation id 派生/binding refName/payload）+ 容错纪律 + lookup 校验语义。
 */
class CitationRegistryTest {

    private fun fake() = FakeRegistryDao()
    private fun registry(fake: FakeRegistryDao, now: Long = 1000L) = CitationRegistry(fake, clock = { now })

    private val resources =
        """[{"kind":"url","name":"页面A","uri":"https://a.example","snippet":"摘要A"},""" +
            """{"name":"条目B","uri":"https://b.example"}]"""

    @Test
    fun registersCitationsAndBindingFromResources() {
        val f = fake()
        val counts = registry(f).register(
            conversationId = "conv1",
            runId = "run-abcdefgh-1234",
            stepId = "step-xyz-5678",
            toolName = "web_search",
            round = 2,
            resourcesJson = resources,
        )
        assertEquals(2, counts.citations)
        assertEquals(1, counts.bindings)

        // citation 1：kind 显式；id = {kind}-{runId8}-{stepId8}-{i}
        val c0 = f.citations.first { it.id == "url-run-abcd-step-xyz-0" }
        assertEquals("页面A", c0.name)
        assertEquals("https://a.example", c0.uri)
        assertEquals("conv1", c0.conversationId)
        assertEquals("run-abcdefgh-1234", c0.runId)
        assertEquals(1000L, c0.createdAt)
        // metadata=除 kind/name 外全量透传（黑盒原则）——snippet/uri 在案
        assertNotNull(c0.metadataJson)
        assertTrue(c0.metadataJson!!.contains("摘要A"))

        // citation 2：kind 缺省 → url
        val c1 = f.citations.first { it.id == "url-run-abcd-step-xyz-1" }
        assertEquals("url", c1.kind)
        assertEquals("条目B", c1.name)

        // binding：每工具调用一条；refName=turn{round}{tool短名}0（非字母数字剔除+小写+截12）
        val bind = f.bindings.single()
        assertEquals("turn2websearch0", bind.refName)
        assertEquals("websearch", bind.toolKind)
        assertEquals(resources, bind.payloadJson)
        assertEquals("conv1", bind.conversationId)
    }

    @Test
    fun malformedJsonYieldsZeroNoThrow() {
        val f = fake()
        val counts = registry(f).register("c", "r1", "s1", "web_search", 1, "not json at all")
        assertEquals(0, counts.citations)
        assertEquals(0, counts.bindings)
        assertTrue(f.citations.isEmpty())
        assertTrue(f.bindings.isEmpty())
    }

    @Test
    fun blankOrNullYieldsZero() {
        val f = fake()
        val reg = registry(f)
        assertEquals(0, reg.register("c", "r", "s", "web_search", 1, null).citations)
        assertEquals(0, reg.register("c", "r", "s", "web_search", 1, "").citations)
        assertEquals(0, reg.register("c", "r", "s", "web_search", 1, "   ").citations)
        assertTrue(f.bindings.isEmpty()) // 无资源 → 无 binding
    }

    @Test
    fun itemMissingNameSkippedButBindingStillRegistered() {
        // 无名资源跳过（不虚构 name）；binding 仍登记（payload=全量，N-4 消费面完整）
        val f = fake()
        val counts = registry(f).register(
            "c", "run1234567890", "step1234567890", "web_search", 1,
            """[{"uri":"https://x.example"},{"kind":"url","name":"有效","uri":"https://y.example"}]""",
        )
        assertEquals(1, counts.citations)
        assertEquals(1, counts.bindings)
    }

    @Test
    fun kindNormalizedToLowercase() {
        val f = fake()
        registry(f).register(
            "c", "r1", "s1", "web_search", 1,
            """[{"kind":"URL","name":"大写种","uri":"https://u"}]""",
        )
        assertEquals("url", f.citations.single().kind)
    }

    @Test
    fun upsertSemanticsSameIdReplaced() {
        val f = fake()
        val reg = registry(f)
        val src = """[{"kind":"url","name":"v1","uri":"https://1"}]"""
        reg.register("c", "r1", "s1", "web_search", 1, src)
        reg.register("c", "r1", "s1", "web_search", 1, """[{"kind":"url","name":"v2","uri":"https://2"}]""")
        assertEquals(1, f.citations.size) // 同 id REPLACE（非追加）
        assertEquals("v2", f.citations.single().name)
    }

    @Test
    fun lookupHitAndMiss() {
        val f = fake()
        val reg = registry(f)
        reg.register("conv1", "run1", "step1", "web_search", 1, resources)
        // citation lookup：存在=有效（PART 12 校验源）；id={kind}-{runId8}-{stepId8}-{i}
        assertNotNull(reg.lookupCitation("url-run1-step1-0"))
        assertNotNull(reg.lookupCitation("url-run1-step1-1"))
        assertNull(reg.lookupCitation("no-such-id"))
        // 候选仅用于查重，不是最终读取授权；完整链路见 VersionBindingsTest。
        assertEquals(listOf("b-turn1websearch0-step1"), f.bindingCandidateIds("conv1", "run1", "turn1websearch0"))
        assertTrue(f.bindingCandidateIds("conv1", "run1", "turn9-nope").isEmpty())
    }

    @Test
    fun bindingLookupScopedByConversation() {
        // AR-6 回归：同 refName 跨会话同构再生——查询命中本会话，不串绑
        val f = fake()
        val reg = registry(f)
        reg.register("c1", "rA", "sA", "web_search", 1, resources)
        reg.register("c2", "rB", "sB", "web_search", 1, resources)
        assertEquals(listOf("b-turn1websearch0-sA"), f.bindingCandidateIds("c1", "rA", "turn1websearch0"))
        assertEquals(listOf("b-turn1websearch0-sB"), f.bindingCandidateIds("c2", "rB", "turn1websearch0"))
        assertTrue(f.bindingCandidateIds("c3", "rA", "turn1websearch0").isEmpty())
        assertTrue(f.bindingCandidateIds("c2", "rA", "turn1websearch0").isEmpty())
    }

    @Test
    fun deriveCitationIdConsistentWithRegister() {
        // register 登记 id 与 deriveCitationId 同源（SearchToolRegistry ref 内嵌一致性的基础）
        val f = fake()
        registry(f).register("c", "run-abcdefgh-1234", "step-xyz-5678", "web_search", 1, resources)
        assertEquals(
            CitationRegistry.deriveCitationId("url", "run-abcdefgh-1234", "step-xyz-5678", 0),
            f.citations.first { it.id.endsWith("-0") }.id,
        )
        // runId/stepId 缺失 → null（调用方决定降级策略：ref 不内嵌/登记兜底 id）
        assertNull(CitationRegistry.deriveCitationId("url", null, "s", 0))
        assertNull(CitationRegistry.deriveCitationId("url", "r", null, 0))
        assertNull(CitationRegistry.deriveCitationId("url", "", "s", 0))
    }

    @Test
    fun conversationScopedQueries() {
        val f = fake()
        val reg = registry(f)
        reg.register("convA", "runA1", "sA", "web_search", 1, resources)
        reg.register("convB", "runB1", "sB", "web_search", 1, resources)
        assertEquals(2, f.citationsOfConversation("convA").size)
        assertEquals(2, f.citationsOfConversation("convB").size)
        assertEquals(2, f.citationsOfRun("runA1").size)
        assertEquals(1, f.bindingsOfRun("runB1").size)
    }
}
