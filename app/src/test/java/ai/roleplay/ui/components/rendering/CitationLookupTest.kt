package ai.roleplay.ui.components.rendering

import ai.roleplay.data.db.entity.CitationEntity
import ai.roleplay.domain.agent.FakeRegistryDao
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * AR-2 残余（Astra 02 报告 §②/§⑤ 测试①）：CitationUiState 三态纯解析 + ref 提取 + DAO 镜像语义。
 * 生产胶水测试——不依赖 Compose/Room（纯函数+Fake 镜像；真实 SQL/Compose 接线列设备清单）。
 */
class CitationLookupTest {

    private fun cit(id: String, name: String = "来源$id", uri: String? = "https://e.com/$id") =
        CitationEntity(id = id, kind = "url", name = name, uri = uri, runId = "r", stepId = "s")

    @Test
    fun notLoadedResolvesLoading() {
        // 加载中 ≠ 缺失（原实现 null→「引用不存在」=假缺失，本批关闭）
        assertEquals(CitationOutcome.Loading, resolveCitation(CitationUiState.NotLoaded, "any-id"))
    }

    @Test
    fun loadedHitResolvesFound() {
        val state = CitationUiState.Loaded(mapOf("a" to cit("a")))
        val outcome = resolveCitation(state, "a")
        assertTrue(outcome is CitationOutcome.Found)
        assertEquals("来源a", (outcome as CitationOutcome.Found).entity.name)
    }

    @Test
    fun loadedMissResolvesMissing() {
        val state = CitationUiState.Loaded(mapOf("a" to cit("a")))
        assertEquals(CitationOutcome.Missing, resolveCitation(state, "b"))
    }

    @Test
    fun loadFailedResolvesFailedWithReason() {
        // 失败可见（不与缺失混同——原 runCatching 吞没缺口关闭）
        val outcome = resolveCitation(CitationUiState.LoadFailed("db locked"), "a")
        assertTrue(outcome is CitationOutcome.Failed)
        assertEquals("db locked", (outcome as CitationOutcome.Failed).reason)
    }

    @Test
    fun refExtractionCoversEmbeddedFormat() {
        // N-3b-2 内嵌格式 [ref:xxx]——分页补齐提取
        val contents = listOf(
            "结果见 [ref:url-abc12345-step1-0] 与 [ref:image-xyz]。",
            "无引用文本",
            "[ref:duplicate] 重复 [ref:duplicate] 去重",
        )
        assertEquals(setOf("url-abc12345-step1-0", "image-xyz", "duplicate"), CitationRefs.extract(contents))
    }

    @Test
    fun refExtractionCoversJsxAttrFormat() {
        // GPT-6.3 Astra 03③实测：渲染器消费 JSX ref="…" 属性形态——消息内容实际形态（原仅 bracket=提取恒空）
        val contents = listOf(
            """<cite ref="url-run1-step1-0">来源</cite> 与 <filecite ref="doc-abc"/>""",
            """<link ref="url-x" title="t"/> 普通文本""",
        )
        assertEquals(setOf("url-run1-step1-0", "doc-abc", "url-x"), CitationRefs.extract(contents))
        // 双形态混合去重
        val mixed = listOf("""<cite ref="same-id">a</cite> [ref:same-id] 与 [ref:other]""")
        assertEquals(setOf("same-id", "other"), CitationRefs.extract(mixed))
    }

    @Test
    fun refExtractionEmptyForNoRefs() {
        assertTrue(CitationRefs.extract(listOf("普通文本", "```chart\n{}")) .isEmpty())
    }

    @Test
    fun fakeDaoCitationsByIdsMirrorsSql() {
        // Fake 镜像语义：IN 查询命中/未命中/空集合 + 会话限定（GPT-6.3 Astra③：与预载口径一致）
        val dao = FakeRegistryDao()
        dao.upsertCitation(cit("x").copy(conversationId = "c1"))
        dao.upsertCitation(cit("y").copy(conversationId = "c1"))
        dao.upsertCitation(cit("z-other-conv").copy(conversationId = "c2"))
        assertEquals(setOf("x", "y"), dao.citationsByIds(listOf("x", "y", "z-other-conv"), "c1").map { it.id }.toSet())
        assertTrue("他会话登记不得补入（口径一致）", dao.citationsByIds(listOf("z-other-conv"), "c1").isEmpty())
        assertEquals(listOf("z-other-conv"), dao.citationsByIds(listOf("z-other-conv"), "c2").map { it.id })
        assertTrue(dao.citationsByIds(listOf("nope"), "c1").isEmpty())
        assertTrue(dao.citationsByIds(emptyList(), "c1").isEmpty())
    }

    @Test
    fun failedIdsResolveFailedNotMissing() {
        // GPT-6.3 Astra③：补拉失败 id → Failed（不得误报 Missing）；查询成功无登记 → Missing（编造 ref 诚实态）
        val state = CitationUiState.Loaded(mapOf("a" to cit("a")), failedIds = setOf("b"))
        assertEquals(CitationOutcome.Missing, resolveCitation(state, "no-such-id")) // 查询成功无登记=Missing
        val failed = resolveCitation(state, "b")
        assertTrue(failed is CitationOutcome.Failed) // 补拉失败=Failed
    }
}