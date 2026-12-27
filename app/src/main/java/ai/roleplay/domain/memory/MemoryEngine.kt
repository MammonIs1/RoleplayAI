package ai.roleplay.domain.memory

import ai.roleplay.data.db.dao.MemoryDao
import ai.roleplay.data.db.entity.MemoryEntity
import ai.roleplay.data.db.entity.MemoryEventEntity
import ai.roleplay.domain.provider.ChatMessage
import ai.roleplay.domain.provider.ChatRequest
import ai.roleplay.domain.provider.ModelProvider
import java.util.UUID

/**
 * 记忆引擎（任务书第六/七部分）：
 * - 规则授权制：只有用户开启自动提取才执行（开关持久化在 AppSettings）；
 * - 提取 → 冲突检测（同 owner+subject+predicate）→ 新增 / 记录冲突（新记忆标 unconfirmed）/ 无变化；
 * - 全程写 memory_events 审计；用户可在记忆管理页裁决（合并/替换/失效/删除）。
 */
class MemoryEngine(private val dao: MemoryDao) {

    data class Candidate(
        val subject: String,
        val predicate: String?,
        val content: String,
        val factClass: String = "confirmed",
    )

    data class CommitSummary(
        val added: Int = 0,
        val conflicts: Int = 0,
        val unchanged: Int = 0,
        val logs: List<String> = emptyList(),
    )

    /** 从一段对话提取候选记忆（专用 Prompt，独立调用）。 */
    fun extract(
        provider: ModelProvider,
        model: String,
        history: List<ChatMessage>,
        transcriptLimit: Int = 8,
    ): List<Candidate> {
        val text = history.takeLast(transcriptLimit)
            .joinToString("\n") { "${it.role}: ${it.content}" }
        val out = provider.generate(
            ChatRequest(
                listOf(
                    ChatMessage(
                        "system",
                        "你是记忆提取器。从对话中提取稳定事实（人物设定/关系变化/重要事件/偏好）。" +
                            "每行一条，格式：主体|谓词|内容|事实分类（confirmed/subjective/inferred/unconfirmed）。" +
                            "没有则输出空。不要输出解释或编号。",
                    ),
                    ChatMessage("user", text),
                ),
                modelConfigId = model,
                params = mapOf("max_tokens" to 400L, "temperature" to 0.1),
            ),
        )
        return parseCandidates(out)
    }

    fun parseCandidates(raw: String): List<Candidate> {
        val allowed = setOf("confirmed", "subjective", "inferred", "unconfirmed")
        return raw.lineSequence()
            .map { it.trim().removePrefix("-").removePrefix("·").trim() }
            .filter { it.isNotBlank() && it.contains("|") }
            .mapNotNull { line ->
                val parts = line.split("|", limit = 4).map { it.trim() }
                val content = parts.getOrNull(2).orEmpty()
                if (content.isBlank()) return@mapNotNull null
                val cls = parts.getOrNull(3)?.lowercase()?.takeIf { it in allowed } ?: "confirmed"
                Candidate(
                    subject = parts.getOrNull(0).orEmpty().ifBlank { "未知" },
                    predicate = parts.getOrNull(1)?.takeIf { it.isNotBlank() },
                    content = content,
                    factClass = cls,
                )
            }
            .toList()
    }

    /** 冲突检测 + 写入。 */
    fun commitExtracted(
        conversationId: String,
        ownerId: String?,
        candidates: List<Candidate>,
        source: String = "auto_extract",
    ): CommitSummary {
        val logs = mutableListOf<String>()
        var added = 0
        var conflicts = 0
        var unchanged = 0
        candidates.forEach { c ->
            val conflictsOld = dao.bySubject(ownerId ?: "global", c.subject)
                .filter { it.ownerId == ownerId && (c.predicate == null || it.predicate == c.predicate || it.predicate == null) }
            val now = System.currentTimeMillis()
            val same = conflictsOld.firstOrNull { it.content == c.content && it.factClass != "expired" }
            if (same != null) {
                unchanged++
                logs += "无变化：${c.subject}"
                return@forEach
            }
            if (conflictsOld.isEmpty()) {
                val id = UUID.randomUUID().toString()
                dao.upsert(
                    MemoryEntity(
                        id = id, scope = "long", ownerId = ownerId, conversationId = conversationId,
                        worldId = null, factClass = c.factClass, content = c.content, source = source,
                        subject = c.subject, predicate = c.predicate,
                        createdAt = now, updatedAt = now,
                    ),
                )
                dao.insertEvent(event(id, "create", null, c.content, source))
                added++
                logs += "新增：${c.subject}"
            } else {
                val old = conflictsOld.first()
                if (old.factClass == "expired" && old.content == c.content) {
                    // 过期记忆被重新确认 → 恢复
                    dao.upsert(old.copy(factClass = c.factClass, updatedAt = now, source = source))
                    dao.insertEvent(event(old.id, "restore", old.factClass, c.content, source))
                    added++
                    logs += "恢复：${c.subject}"
                } else {
                    // 冲突：保留旧记忆，新内容作为 unconfirmed 候选并记冲突事件
                    val newId = UUID.randomUUID().toString()
                    dao.upsert(
                        MemoryEntity(
                            id = newId, scope = "long", ownerId = ownerId, conversationId = conversationId,
                            worldId = null, factClass = "unconfirmed", content = c.content, source = source,
                            subject = c.subject, predicate = c.predicate,
                            createdAt = now, updatedAt = now,
                        ),
                    )
                    dao.insertEvent(event(old.id, "conflict", old.content, c.content, source))
                    dao.insertEvent(event(newId, "create", null, c.content, source))
                    conflicts++
                    logs += "冲突（待裁决）：${c.subject} · ${old.content.take(20)} ↔ ${c.content.take(20)}"
                }
            }
        }
        return CommitSummary(added, conflicts, unchanged, logs)
    }

    /** 用户裁决：将 sourceId 的内容替换 targetId，并记审计；source 标 expired。 */
    fun resolveConflict(targetId: String, sourceId: String, replaceWithSource: Boolean, source: String = "manual_resolve") {
        val target = dao.get(targetId) ?: return
        val incoming = dao.get(sourceId) ?: return
        val now = System.currentTimeMillis()
        if (replaceWithSource) {
            dao.upsert(target.copy(content = incoming.content, factClass = "confirmed", updatedAt = now))
            dao.insertEvent(event(target.id, "merge", target.content, incoming.content, source))
        } else {
            dao.upsert(incoming.copy(factClass = "expired", updatedAt = now))
            dao.insertEvent(event(incoming.id, "expire", incoming.content, incoming.content, source))
        }
    }

    /** 合并两条记忆：保留 target，source 标记 expired。 */
    fun merge(targetId: String, sourceId: String, mergedContent: String, source: String = "manual_merge") {
        val target = dao.get(targetId) ?: return
        val incoming = dao.get(sourceId) ?: return
        val now = System.currentTimeMillis()
        dao.upsert(target.copy(content = mergedContent, factClass = "confirmed", updatedAt = now))
        dao.upsert(incoming.copy(factClass = "expired", updatedAt = now))
        dao.insertEvent(event(target.id, "merge", target.content, mergedContent, source))
        dao.insertEvent(event(incoming.id, "expire", incoming.content, incoming.content, source))
    }

    /** 手动失效（保留审计记录）。 */
    fun expire(memoryId: String, source: String = "manual") {
        val m = dao.get(memoryId) ?: return
        dao.upsert(m.copy(factClass = "expired", updatedAt = System.currentTimeMillis()))
        dao.insertEvent(event(m.id, "expire", m.content, m.content, source))
    }

    /** 手动创建/编辑并记审计。 */
    fun saveManual(
        id: String?, content: String, factClass: String, weight: Double, pinned: Boolean,
        scope: String, subject: String? = null, predicate: String? = null,
    ) {
        val now = System.currentTimeMillis()
        val old = id?.let { dao.get(it) }
        if (old == null) {
            val nid = UUID.randomUUID().toString()
            dao.upsert(
                MemoryEntity(
                    id = nid, scope = scope, ownerId = null, conversationId = null, worldId = null,
                    factClass = factClass, content = content, weight = weight, pinned = pinned,
                    source = "manual", subject = subject, predicate = predicate,
                    createdAt = now, updatedAt = now,
                ),
            )
            dao.insertEvent(event(nid, "create", null, content, "manual"))
        } else {
            dao.upsert(old.copy(content = content, factClass = factClass, weight = weight, pinned = pinned, updatedAt = now))
            if (old.content != content || old.factClass != factClass) {
                dao.insertEvent(event(old.id, "update", old.content, content, "manual_edit"))
            }
        }
    }

    private fun event(memoryId: String, action: String, before: String?, after: String?, source: String) =
        MemoryEventEntity(
            id = UUID.randomUUID().toString(), memoryId = memoryId, action = action,
            beforeJson = before, afterJson = after, source = source,
            createdAt = System.currentTimeMillis(),
        )
}
