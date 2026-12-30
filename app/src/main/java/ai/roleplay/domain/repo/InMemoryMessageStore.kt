package ai.roleplay.domain.repo

import ai.roleplay.core.model.ConversationMode

/**
 * 内存实现：单元测试与开发期使用。LinkedHashMap 保证确定性顺序。
 * Room 实现（P0-2 数据层）遵循同一契约。
 */
class InMemoryMessageStore : MessageStore {

    private val conversations = LinkedHashMap<String, ConversationRow>()
    private val branches = LinkedHashMap<String, BranchRow>()
    private val messages = LinkedHashMap<String, MessageRow>()
    private val versions = LinkedHashMap<String, MessageVersionRow>()
    private val branchRows = LinkedHashMap<String, MutableList<BranchMessageRow>>()

    // ---- 会话 ----
    override fun createConversation(row: ConversationRow) {
        conversations[row.id] = row
    }

    override fun getConversation(id: String): ConversationRow? = conversations[id]

    override fun allConversations(): List<ConversationRow> = conversations.values.toList()

    override fun setActiveBranch(conversationId: String, branchId: String) {
        val c = conversations[conversationId] ?: error("conversation not found: $conversationId")
        conversations[conversationId] = c.copy(activeBranchId = branchId)
    }

    override fun setModelConfig(conversationId: String, modelConfigId: String?) {
        val c = conversations[conversationId] ?: error("conversation not found: $conversationId")
        conversations[conversationId] = c.copy(modelConfigId = modelConfigId)
    }

    override fun setReasoningLevel(conversationId: String, level: String?) {
        val c = conversations[conversationId] ?: error("conversation not found: $conversationId")
        conversations[conversationId] = c.copy(reasoningLevel = level)
    }

    override fun setMode(conversationId: String, mode: ConversationMode) {
        val c = conversations[conversationId] ?: error("conversation not found: $conversationId")
        conversations[conversationId] = c.copy(mode = mode)
    }

    override fun setTemperatureOverride(conversationId: String, temperature: Double?) {
        val c = conversations[conversationId] ?: error("conversation not found: $conversationId")
        conversations[conversationId] = c.copy(temperature = temperature)
    }

    override fun setAutoTitle(conversationId: String, title: String) {
        val c = conversations[conversationId] ?: error("conversation not found: $conversationId")
        conversations[conversationId] = c.copy(title = title, titleAuto = true)
    }

    override fun renameConversation(conversationId: String, title: String) {
        val c = conversations[conversationId] ?: error("conversation not found: $conversationId")
        conversations[conversationId] = c.copy(title = title, titleAuto = false)
    }

    override fun setArchived(conversationId: String, archived: Boolean) {
        val c = conversations[conversationId] ?: error("conversation not found: $conversationId")
        conversations[conversationId] = c.copy(archived = archived)
    }

    // ---- P1-6：会话级设置标志 ----
    override fun getConversationFlag(conversationId: String, key: String): Boolean {
        val c = conversations[conversationId] ?: return false
        return runCatching { org.json.JSONObject(c.settingsJson).optBoolean(key, false) }.getOrDefault(false)
    }

    override fun setConversationFlag(conversationId: String, key: String, value: Boolean) {
        val c = conversations[conversationId] ?: return
        val obj = runCatching { org.json.JSONObject(c.settingsJson) }.getOrDefault(org.json.JSONObject())
        obj.put(key, value)
        conversations[conversationId] = c.copy(settingsJson = obj.toString())
    }

    // ---- AR-27b：会话级 Agent 绑定（镜像 Room 语义；specs/07 §3.2）----
    override fun getConversationAgentId(conversationId: String): String? {
        val c = conversations[conversationId] ?: return null
        return runCatching {
            val v = org.json.JSONObject(c.settingsJson).opt("agentId")
            if (v == null || v == org.json.JSONObject.NULL || (v is String && v.isEmpty())) null else v.toString()
        }.getOrNull()
    }

    override fun setConversationAgentId(conversationId: String, agentId: String?) {
        val c = conversations[conversationId] ?: return
        val obj = runCatching { org.json.JSONObject(c.settingsJson) }.getOrDefault(org.json.JSONObject())
        if (agentId == null) obj.remove("agentId") else obj.put("agentId", agentId)
        conversations[conversationId] = c.copy(settingsJson = obj.toString())
    }

    override fun setCharacterIds(conversationId: String, characterIds: List<String>) {
        val c = conversations[conversationId] ?: return
        conversations[conversationId] = c.copy(characterIdsJson = org.json.JSONArray(characterIds).toString())
    }

    override fun deleteConversationCascade(conversationId: String) {
        val branchIds = branches.values.filter { it.conversationId == conversationId }.map { it.id }
        branchIds.forEach { branchRows.remove(it) }
        branches.values.removeAll { it.conversationId == conversationId }
        val msgIds = messages.values.filter { it.conversationId == conversationId }.map { it.id }
        versions.values.removeAll { it.messageId in msgIds }
        messages.values.removeAll { it.conversationId == conversationId }
        conversations.remove(conversationId)
    }

    // ---- 分支 ----
    override fun createBranch(row: BranchRow) {
        branches[row.id] = row
        branchRows[row.id] = mutableListOf()
    }

    override fun getBranch(id: String): BranchRow? = branches[id]

    override fun branchesOf(conversationId: String): List<BranchRow> =
        branches.values.filter { it.conversationId == conversationId }

    override fun renameBranch(branchId: String, name: String) {
        val b = branches[branchId] ?: error("branch not found: $branchId")
        branches[branchId] = b.copy(name = name)
    }

    override fun deleteBranch(branchId: String) {
        branches.remove(branchId)
        branchRows.remove(branchId)
    }

    // ---- 消息实体 ----
    override fun createMessage(row: MessageRow) {
        messages[row.id] = row
    }

    override fun getMessage(id: String): MessageRow? = messages[id]

    // ---- 版本 ----
    override fun createVersion(row: MessageVersionRow) {
        versions[row.id] = row
    }

    override fun getVersion(id: String): MessageVersionRow? = versions[id]

    override fun updateVersionContent(versionId: String, content: String, metadataJson: String) {
        versions[versionId]?.let { versions[versionId] = it.copy(content = content, metadataJson = metadataJson) }
    }

    override fun versionsOf(messageId: String): List<MessageVersionRow> =
        versions.values.filter { it.messageId == messageId }

    // ---- 分支有效历史 ----
    override fun searchMessages(branchId: String, query: String, limit: Int): List<SearchHitRow> =
        branchMessagesWithContent(branchId)
            .filter { (it.content ?: "").contains(query, ignoreCase = true) }
            .sortedByDescending { it.position }
            .take(limit)
            .map { SearchHitRow(it.messageId, it.position, it.speakerType, it.content ?: "") }

    override fun findOrphanMessages(): List<MessageRow> {
        val inBranch = branchRows.values.flatten().map { it.messageId }.toSet()
        return messages.values.filter { it.id !in inBranch }
    }

    override fun appendToBranch(branchId: String, messageId: String, versionId: String): Int {
        val rows = branchRows[branchId] ?: error("branch not found: $branchId")
        val pos = (rows.maxOfOrNull { it.position } ?: 0) + 1
        rows.add(BranchMessageRow(pos, messageId, versionId))
        return pos
    }

    override fun insertIntoBranch(branchId: String, position: Int, messageId: String, versionId: String) {
        val rows = branchRows[branchId] ?: error("branch not found: $branchId")
        val shifted = rows.map { if (it.position >= position) it.copy(position = it.position + 1) else it }
        branchRows[branchId] =
            (shifted + BranchMessageRow(position, messageId, versionId)).sortedBy { it.position }.toMutableList()
    }

    override fun branchMessages(branchId: String, includeDeleted: Boolean): List<BranchMessageRow> {
        val rows = branchRows[branchId] ?: return emptyList()
        return rows.filter { includeDeleted || !it.deleted }.sortedBy { it.position }
    }

    override fun maxPosition(branchId: String): Int =
        branchRows[branchId]?.maxOfOrNull { it.position } ?: 0

    override fun branchMessagesWithContent(branchId: String, fromPosition: Int): List<BranchMessageFullRow> {
        val rows = branchRows[branchId]?.filter { !it.deleted && it.position > fromPosition }?.sortedBy { it.position } ?: return emptyList()
        return rows.map { r ->
            val m = messages[r.messageId]
            val v = versions[r.versionId]
            BranchMessageFullRow(
                position = r.position, messageId = r.messageId, versionId = r.versionId,
                speakerType = m?.speakerType?.name, speakerId = m?.speakerId,
                content = v?.content, metadataJson = v?.metadataJson, createdAt = v?.createdAt,
                versionCount = versions.values.count { it.messageId == r.messageId },
                locked = r.locked,
            )
        }
    }

    override fun pinVersion(branchId: String, messageId: String, versionId: String) {
        val rows = branchRows[branchId] ?: error("branch not found: $branchId")
        val idx = rows.indexOfFirst { it.messageId == messageId }
        require(idx >= 0) { "message $messageId not in branch $branchId" }
        rows[idx] = rows[idx].copy(versionId = versionId)
    }

    override fun softDeleteBranchMessage(branchId: String, messageId: String) {
        val rows = branchRows[branchId] ?: error("branch not found: $branchId")
        val idx = rows.indexOfFirst { it.messageId == messageId }
        require(idx >= 0) { "message $messageId not in branch $branchId" }
        rows[idx] = rows[idx].copy(deleted = true)
    }

    override fun toggleLocked(branchId: String, messageId: String) {
        val rows = branchRows[branchId] ?: return
        val idx = rows.indexOfFirst { it.messageId == messageId }
        if (idx >= 0) rows[idx] = rows[idx].copy(locked = !rows[idx].locked)
    }

    override fun restoreBranchMessage(branchId: String, messageId: String) {
        val rows = branchRows[branchId] ?: error("branch not found: $branchId")
        val idx = rows.indexOfFirst { it.messageId == messageId }
        require(idx >= 0) { "message $messageId not in branch $branchId" }
        rows[idx] = rows[idx].copy(deleted = false)
    }

    // ---- 仅测试/调试用内省 ----
    fun allMessages(): List<MessageRow> = messages.values.toList()
    fun allVersions(): List<MessageVersionRow> = versions.values.toList()
    fun allBranches(): List<BranchRow> = branches.values.toList()
}
