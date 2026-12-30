package ai.roleplay.ui.chat

import ai.roleplay.data.db.dao.RegistryDao
import ai.roleplay.domain.repo.BranchMessageFullRow
import ai.roleplay.domain.repo.MessageStore
import ai.roleplay.ui.components.rendering.CitationOutcome
import ai.roleplay.ui.components.rendering.CitationRefs
import ai.roleplay.ui.components.rendering.CitationUiState
import ai.roleplay.ui.components.rendering.resolveCitation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** 消息、分页地板和引用一起交付；即使 Compose 暂时还在展示旧页，查到的也是旧页自己的快照。 */
internal data class ChatWindow(
    val branchId: String? = null,
    val floor: Int = 0,
    val messages: List<ChatUiMessage> = emptyList(),
    val citations: CitationUiState = CitationUiState.NotLoaded,
) {
    fun lookup(id: String): CitationOutcome = resolveCitation(citations, id)
}

/** 同一 VM 只有一个窗口写者。先排队，再读取分支/地板及 Room；不拿锁前的消息或引用做合并。 */
internal class ChatHistory(
    private val conversationId: String,
    private val store: MessageStore,
    private val registry: RegistryDao,
    private val mapRow: (BranchMessageFullRow) -> ChatUiMessage,
    private val pageSize: Int = 200,
) {
    private val writer = Mutex()
    private val current = MutableStateFlow(ChatWindow())
    val window = current.asStateFlow()

    private suspend fun update(read: (ChatWindow) -> ChatWindow) = writer.withLock {
        val next = withContext(Dispatchers.IO) { read(current.value) }
        currentCoroutineContext().ensureActive()
        current.value = next
    }

    suspend fun reload() = update {
        val branch = store.getConversation(conversationId)?.activeBranchId ?: return@update ChatWindow()
        val floor = (store.maxPosition(branch) - pageSize).coerceAtLeast(0)
        readWindow(branch, floor)
    }

    /** 手动一页，搜索命中最多十页。现有 DAO 本就返回地板以上全部行，直接重建，避免拼接变动前后的版本。 */
    suspend fun older(target: Int? = null) = update { old ->
        val branch = old.branchId ?: return@update old
        if (old.floor == 0 || (target != null && target > old.floor)) return@update old
        if (store.getConversation(conversationId)?.activeBranchId != branch) return@update old
        var floor = old.floor
        repeat(if (target == null) 1 else 10) {
            if (target == null || target <= floor) floor = (floor - pageSize).coerceAtLeast(0)
        }
        readWindow(branch, floor)
    }

    /** 空正文轮也可能刚完成登记。保持当前已载入的页，不用“最近 2000 条”覆盖旧页补齐。 */
    suspend fun refreshCitations() = update { it.copy(citations = loadCitations(it.messages)) }

    private fun readWindow(branch: String, floor: Int): ChatWindow {
        val messages = store.branchMessagesWithContent(branch, floor).map(mapRow)
        val next = ChatWindow(branch, floor, messages, loadCitations(messages))
        // 切换分支写库不持有本读锁。查询期间已换分支时丢弃在途结果，留给随后排队的刷新。
        return if (store.getConversation(conversationId)?.activeBranchId == branch) next else current.value
    }

    private fun loadCitations(messages: List<ChatUiMessage>): CitationUiState {
        val found = try {
            registry.citationsOfConversation(conversationId, 2_000)
                .filter { it.conversationId == conversationId }.associateByTo(mutableMapOf()) { it.id }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return CitationUiState.LoadFailed("引用预载失败")
        }
        val requested = CitationRefs.extract(messages.filterNot { it.isUser }.map { it.content })
        val failed = mutableSetOf<String>()
        // 兼容 SQLite 999 参数上限，另留会话 id 占位。一次失败不能污染其余批次。
        for (batch in requested.filterNot(found::containsKey).chunked(900)) {
            try {
                registry.citationsByIds(batch, conversationId)
                    .filter { it.conversationId == conversationId }.associateByTo(found) { it.id }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failed.addAll(batch)
            }
        }
        return CitationUiState.Loaded(found, failed)
    }
}
