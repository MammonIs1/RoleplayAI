package ai.roleplay.domain.usecase

import ai.roleplay.domain.repo.BranchRow
import ai.roleplay.domain.repo.MessageStore
import java.util.UUID

/**
 * 历史分支操作（docs/message-system.md 8.7）。
 *
 * forkFrom：复制活跃分支中 ≤ 分叉点（含）的有效消息到新分支，切换活跃分支。
 * 原分支所有行（含 pin）零改动——新分支的后续编辑只影响新分支。
 */
class BranchUseCase(
    private val store: MessageStore,
    private val idGen: () -> String = { UUID.randomUUID().toString() },
) {

    /** 从分叉点创建新分支并切换。forkMessageId=null 表示从根分叉（空分支）。 */
    fun forkFrom(conversationId: String, forkMessageId: String?, newName: String): BranchRow {
        val conv = store.getConversation(conversationId) ?: error("conversation not found: $conversationId")
        val srcId = conv.activeBranchId ?: error("conversation has no active branch")
        val src = store.getBranch(srcId) ?: error("branch not found: $srcId")

        val rows = store.branchMessages(srcId).filter { !it.deleted }.sortedBy { it.position }
        val copied = if (forkMessageId == null) {
            emptyList()
        } else {
            val hit = rows.firstOrNull { it.messageId == forkMessageId }
                ?: error("fork message $forkMessageId not in active branch")
            rows.takeWhile { it.position <= hit.position }
        }

        val newBranch = BranchRow(
            id = idGen(),
            conversationId = conversationId,
            name = newName,
            parentBranchId = src.id,
            forkMessageId = forkMessageId,
            isMain = false,
        )
        store.createBranch(newBranch)
        copied.forEach { store.appendToBranch(newBranch.id, it.messageId, it.versionId) }
        store.setActiveBranch(conversationId, newBranch.id)
        return newBranch
    }

    fun switchTo(conversationId: String, branchId: String) {
        require(store.getBranch(branchId) != null) { "branch not found: $branchId" }
        store.setActiveBranch(conversationId, branchId)
    }

    fun rename(branchId: String, newName: String) {
        store.renameBranch(branchId, newName)
    }

    /**
     * 删除分支（P1-8）：仅允许删除非主线、非活跃的分支。
     * 只删 branch 行与其 branch_messages 排列；消息实体与版本保留，其它分支不受影响。
     */
    fun delete(conversationId: String, branchId: String) {
        val conv = store.getConversation(conversationId) ?: error("conversation not found: $conversationId")
        val branch = store.getBranch(branchId) ?: error("branch not found: $branchId")
        require(!branch.isMain) { "主线分支不可删除" }
        require(conv.activeBranchId != branchId) { "当前活跃分支不可删除，请先切换" }
        store.deleteBranch(branchId)
    }
}
