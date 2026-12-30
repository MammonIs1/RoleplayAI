package ai.roleplay.domain.agent

import ai.roleplay.data.db.dao.RegistryDao
import ai.roleplay.data.db.entity.BindingEntity
import ai.roleplay.data.db.entity.CitationEntity

/**
 * N-3b-1 · RegistryDao 内存替身（镜像 SQL 语义，CitationRegistry 测试标配——FakeAgentRunDao 同范式）。
 * REPLACE upsert 语义=同 id 覆盖；查询排序镜像 Room DAO 声明。
 */
class FakeRegistryDao : RegistryDao {
    val citations = mutableListOf<CitationEntity>()
    val bindings = mutableListOf<BindingEntity>()

    override fun upsertCitation(entity: CitationEntity) {
        citations.removeAll { it.id == entity.id }
        citations += entity
    }

    override fun getCitation(id: String): CitationEntity? = citations.firstOrNull { it.id == id }

    override fun citationsOfConversation(cid: String, limit: Int): List<CitationEntity> =
        citations.filter { it.conversationId == cid }.sortedByDescending { it.createdAt }.take(limit)

    override fun citationsByIds(ids: List<String>, cid: String): List<CitationEntity> {
        val idSet = ids.toSet()
        return citations.filter { it.id in idSet && it.conversationId == cid }
    }

    override fun citationsOfRun(runId: String): List<CitationEntity> =
        citations.filter { it.runId == runId }.sortedBy { it.createdAt }

    override fun upsertBinding(entity: BindingEntity) {
        bindings.removeAll { it.id == entity.id }
        bindings += entity
    }

    override fun getBinding(refName: String, cid: String?): BindingEntity? =
        bindings.filter { it.refName == refName && (if (cid == null) it.conversationId == null else it.conversationId == cid) }
            .minByOrNull { it.createdAt } // 镜像 SQL ORDER BY createdAt ASC LIMIT 1

    // ---- AR-9/AR-10 生命周期契约镜像 ----
    override fun allCitations(): List<CitationEntity> = citations.toList()

    override fun allBindings(): List<BindingEntity> = bindings.toList()

    override fun deleteCitationsOfConversation(cid: String) {
        citations.removeAll { it.conversationId == cid }
    }

    override fun deleteBindingsOfConversation(cid: String) {
        bindings.removeAll { it.conversationId == cid }
    }

    override fun bindingsOfRun(runId: String): List<BindingEntity> =
        bindings.filter { it.runId == runId }.sortedBy { it.createdAt }
}
