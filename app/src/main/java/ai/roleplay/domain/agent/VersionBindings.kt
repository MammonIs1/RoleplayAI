package ai.roleplay.domain.agent

import ai.roleplay.core.model.SpeakerType
import ai.roleplay.data.db.dao.RegistryDao
import kotlinx.coroutines.CancellationException

internal sealed interface BindingLookup {
    data object UnknownSource : BindingLookup
    data object Undeclared : BindingLookup
    data object Ambiguous : BindingLookup
    data object Missing : BindingLookup
    data object Oversized : BindingLookup
    data object LoadFailure : BindingLookup

    /** 只证明登记归属，不代表字段可读。原载荷不外传；离开读事务后在后台取一次投影。 */
    class Matched(val runId: String, val step: BindingStep, payloadJson: String) : BindingLookup {
        val projection: BindingProjection by lazy { step.projectResources(payloadJson) }
    }
}

/** AR-6：后台同步查询；生产由 AppContainer 在同一个 Room 事务读取，避免恢复/删除穿插。 */
internal class VersionBindings(
    private val dao: RegistryDao,
    private val transaction: (() -> BindingLookup) -> BindingLookup,
) {
    fun lookup(conversationId: String, messageId: String, versionId: String, refName: String): BindingLookup = try {
        transaction { resolve(conversationId, messageId, versionId, refName) }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        BindingLookup.LoadFailure
    }

    private fun resolve(cid: String, mid: String, vid: String, refName: String): BindingLookup {
        val owner = dao.bindingOwner(cid, mid, vid) ?: return BindingLookup.UnknownSource
        val receipt = BindingReceipt.decode(owner.metadataJson) ?: return BindingLookup.UnknownSource
        val role = if (receipt.characterId == null) SpeakerType.AGENT else SpeakerType.CHARACTER
        if (receipt.conversationId != cid || receipt.messageId != mid || receipt.versionId != vid ||
            owner.speakerType != role.name || owner.speakerId != (receipt.characterId ?: receipt.agentId) ||
            !dao.matchesBindingRun(cid, receipt.runId, receipt.agentId, receipt.loops)) return BindingLookup.UnknownSource

        val declared = receipt.steps.filter { it.refName == refName }
        if (declared.isEmpty()) return BindingLookup.Undeclared
        val step = declared.singleOrNull() ?: return BindingLookup.Ambiguous
        val ids = dao.bindingCandidateIds(cid, receipt.runId, refName)
        if (ids.isEmpty()) return BindingLookup.Missing
        if (ids.size > 1) return BindingLookup.Ambiguous
        if (ids.single() != step.bindingId) return BindingLookup.UnknownSource
        val row = dao.bindingPayload(
            step.bindingId, cid, receipt.runId, step.stepId, refName, step.toolKind, BindingJson.MAX_BYTES,
        ) ?: return BindingLookup.UnknownSource
        val payload = row.payloadJson ?: return BindingLookup.Oversized
        return BindingLookup.Matched(receipt.runId, step, payload)
    }
}
