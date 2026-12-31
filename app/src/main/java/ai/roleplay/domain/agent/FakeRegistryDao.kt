package ai.roleplay.domain.agent

import ai.roleplay.core.model.VersionSource
import ai.roleplay.data.db.dao.AgentRunDao
import ai.roleplay.data.db.dao.RegistryDao
import ai.roleplay.data.db.entity.BindingEntity
import ai.roleplay.data.db.entity.CitationEntity
import ai.roleplay.domain.repo.MessageStore

/**
 * N-3b-1 · RegistryDao 内存替身（镜像 SQL 语义，CitationRegistry 测试标配——FakeAgentRunDao 同范式）。
 * REPLACE upsert 语义=同 id 覆盖；查询排序镜像 Room DAO 声明。
 */
class FakeRegistryDao(
    private val messages: MessageStore? = null,
    private val runs: AgentRunDao? = null,
) : RegistryDao {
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

    override fun bindingOwner(cid: String, mid: String, vid: String): RegistryDao.BindingOwner? {
        val message = messages?.getMessage(mid) ?: return null
        val version = messages.getVersion(vid) ?: return null
        if (message.conversationId != cid || version.messageId != mid ||
            version.source != VersionSource.AI_GENERATION || version.parentVersionId != null ||
            version.metadataJson.length > 16_384 || version.metadataJson.toByteArray().size > 16_384) return null
        return RegistryDao.BindingOwner(message.speakerType.name, message.speakerId, version.metadataJson)
    }

    override fun matchesBindingRun(cid: String, runId: String, agentId: String, loops: Int): Boolean {
        val run = runs?.getRun(runId) ?: return false
        return run.conversationId == cid && run.agentId == agentId && run.status == "success" &&
            run.loopCount == loops && loops <= run.maxLoops
    }

    override fun bindingCandidateIds(cid: String, runId: String, refName: String): List<String> =
        bindings.asSequence().filter { it.conversationId == cid && it.runId == runId && it.refName == refName }
            .take(2).map { it.id }.toList()

    override fun bindingPayload(
        id: String, cid: String, runId: String, stepId: String, refName: String, toolKind: String, maxBytes: Int,
    ): RegistryDao.BindingPayload? {
        val step = runs?.getStep(stepId) ?: return null
        if (step.runId != runId || step.kind != "tool_call" || step.status != "success") return null
        val raw = bindings.singleOrNull { it.id == id && it.conversationId == cid && it.runId == runId &&
            it.stepId == stepId && it.refName == refName && it.toolKind == toolKind }?.payloadJson ?: return null
        return RegistryDao.BindingPayload(raw.takeIf { it.length <= maxBytes && it.toByteArray().size <= maxBytes })
    }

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
