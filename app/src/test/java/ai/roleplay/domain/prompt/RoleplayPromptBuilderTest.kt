package ai.roleplay.domain.prompt

import ai.roleplay.data.db.dao.CharacterDao
import ai.roleplay.data.db.dao.KnowledgeDao
import ai.roleplay.data.db.dao.MemoryDao
import ai.roleplay.data.db.dao.PromptDao
import ai.roleplay.data.db.dao.RelationshipDao
import ai.roleplay.data.db.dao.WorldDao
import ai.roleplay.data.db.entity.*
import ai.roleplay.domain.provider.ChatMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RoleplayPromptBuilderTest {

    private val now = 1_000_000L

    private fun character() = CharacterEntity(
        id = "c1", name = "艾莉丝", avatarUri = null, worldId = "w1",
        modelConfigId = null, promptPresetId = null, promptOverride = "保持优雅。",
        behaviorRulesJson = """[{"text":"不替用户决定行动","enabled":true},{"text":"被禁用规则","enabled":false}]""",
        createdAt = 1, updatedAt = 1,
    )

    private fun field(id: String, label: String, value: String = "\"值\"", inPrompt: Boolean = true) = CharacterFieldEntity(
        id = id, characterId = "c1", fieldKey = id, label = label, fieldType = "text",
        valueJson = value, sortOrder = 0, inPrompt = inPrompt,
    )

    private fun entry(id: String, title: String, content: String, keywords: String = "[]", always: Boolean = false, enabled: Boolean = true) =
        WorldbookEntryEntity(
            id = id, worldId = "w1", category = "设定", title = title, content = content,
            keywordsJson = keywords, alwaysActive = always, enabled = enabled,
        )

    private fun memory(id: String, content: String, owner: String? = null, factClass: String = "confirmed", expiresAt: Long? = null) =
        MemoryEntity(
            id = id, scope = "long", ownerId = owner, conversationId = "conv1", worldId = null,
            factClass = factClass, content = content, weight = 1.0, pinned = false, source = "manual",
            createdAt = 1, updatedAt = 1, expiresAt = expiresAt,
        )

    @Test
    fun assemble_includesAllActiveSources_andRecordsBuild() {
        val charDao = FakeCharacterDao(
            characters = mutableMapOf("c1" to character()),
            fields = listOf(field("f1", "外貌", "\"银发\""), field("f2", "隐藏", "\"不该出现\"", inPrompt = false)),
        )
        val worldDao = FakeWorldDao(
            entries = listOf(
                entry("e1", "常驻设定", "世界由浮空岛构成", always = true),
                entry("e2", "王都", "王都在北境，有魔法学院", keywords = """["王都"]"""),
                entry("e3", "无关", "这段不该出现", keywords = """["火星"]"""),
                entry("e4", "禁用", "已禁用内容", always = true, enabled = false),
            ),
            states = listOf(
                WorldStateEntity(id = "s1", worldId = "w1", scope = "global", stateKey = "季节", valueJson = "\"冬\""),
                WorldStateEntity(id = "s2", worldId = "w1", scope = "conversation:conv1", stateKey = "天气", valueJson = "\"雪\""),
                WorldStateEntity(id = "s3", worldId = "w1", scope = "conversation:other", stateKey = "泄密", valueJson = "\"不应出现\""),
            ),
            scenes = listOf(SceneEntity(id = "sc1", worldId = "w1", conversationId = "conv1", name = "学院门口", content = "下雪了")),
        )
        val memDao = FakeMemoryDao(listOf(
            memory("m1", "艾莉丝喜欢看书"),
            memory("m2", "别人的秘密", owner = "c2"),
            memory("m3", "过期记忆", factClass = "expired"),
            memory("m4", "已到期", expiresAt = now - 1),
        ))
        val relDao = FakeRelationshipDao(listOf(
            RelationshipEntity(id = "r1", worldId = "w1", conversationId = "conv1", fromId = "c1", toId = "u1", relType = "friend"),
            RelationshipEntity(id = "r2", worldId = "w1", conversationId = "other", fromId = "c1", toId = "u2", relType = "enemy"),
        ))
        val knowledgeDao = FakeKnowledgeDao(listOf(
            KnowledgeFileEntity(id = "k1", name = "学院手册", content = "## 学院\n\n王都有魔法学院，学院里有很多学生和老师，学习元素魔法。\n\n无关段落：这里没有任何匹配的词语也没有长度问题的其他内容。", enabled = true),
            KnowledgeFileEntity(id = "k2", name = "关闭文件", content = "王都魔法学院关闭文件里的内容很长很长很长很长很长很长。", enabled = false),
        ))
        val promptDao = FakePromptDao(listOf(
            PromptPresetEntity(
                id = "p1", name = "全局模块", parentPresetId = null,
                modulesJson = """[{"id":"1","content":"全局风格要求","enabled":true},{"id":"2","content":"禁用模块","enabled":false}]""",
            ),
        ))
        val builder = RoleplayPromptBuilder(charDao, worldDao, memDao, relDao, knowledgeDao, promptDao, clock = { now })

        val history = listOf(
            ChatMessage("user", "你好，我想去王都看看。"),
            ChatMessage("assistant", "王都欢迎你。"),
        )
        val built = builder.buildFor("conv1", "c1", history, budgetTokens = 5000)

        val system = built.messages.first().content
        assertTrue(system.contains("艾莉丝"))
        assertTrue(system.contains("银发"))
        assertTrue(system.contains("不替用户决定行动"))
        assertFalse(system.contains("被禁用规则"))
        assertFalse(system.contains("隐藏"))
        assertTrue(system.contains("浮空岛"))
        assertTrue(system.contains("魔法学院"))
        assertFalse(system.contains("这段不该出现"))
        assertFalse(system.contains("已禁用内容"))
        assertTrue(system.contains("季节 = \"冬\""))
        assertTrue(system.contains("天气 = \"雪\""))
        assertFalse(system.contains("泄密"))
        assertTrue(system.contains("艾莉丝喜欢看书"))
        assertFalse(system.contains("别人的秘密"))
        assertFalse(system.contains("过期记忆"))
        assertFalse(system.contains("已到期"))
        assertTrue(system.contains("friend"))
        assertFalse(system.contains("enemy"))
        assertTrue(system.contains("学院门口"))
        assertTrue(system.contains("全局风格要求"))
        assertFalse(system.contains("禁用模块"))
        // 知识库命中经 PromptEngine 的 knowledge 模块加入
        assertTrue(system.contains("知识库命中") || system.contains("学院手册"))
        // 历史消息保留
        assertEquals("user", built.messages[1].role)
        assertEquals("你好，我想去王都看看。", built.messages[1].content)

        builder.recordBuild("conv1", null, built)
        val saved = promptDao.latestBuild("conv1")!!
        assertEquals(built.totalTokens, saved.totalTokens)
        assertTrue(saved.modulesJson.contains("character"))
        assertTrue(saved.modulesJson.contains("worldbook"))
        // W0-05b：默认存脱敏摘要（不含完整正文，隐私政策）
        assertTrue(saved.finalMessagesJson.contains("\"redacted\":true"))
        assertFalse(saved.finalMessagesJson.contains("你好，我想去王都看看。"))
        // 诊断模式 keepFullBody=true 才存全文
        builder.recordBuild("conv1", null, built, keepFullBody = true)
        val savedFull = promptDao.latestBuild("conv1")!!
        assertTrue(savedFull.finalMessagesJson.contains("你好，我想去王都看看。"))
    }

    @Test
    fun knowledgeHits_areScoredAndLimited() {
        val files = listOf(
            KnowledgeFileEntity(id = "k1", name = "a.md", content = "段落一：魔法学院与王都都出现了，长度足够长足够长足够长足够长足够长。\n\n段落二：只提到魔法，长度也足够长足够长足够长足够长足够长足够长。", enabled = true),
        )
        val hits = RoleplayPromptBuilder.scoreHits(files, listOf("魔法学院", "王都"), limit = 1)
        assertEquals(1, hits.size)
        assertTrue(hits.first().contains("段落一"))
    }

    @Test
    fun extractTerms_splitsChineseAndEnglish() {
        val terms = RoleplayPromptBuilder.extractTerms("去王都找 Alice 学魔法a 123")
        assertTrue(terms.contains("王都"))
        assertTrue(terms.contains("Alice"))
        assertTrue(terms.contains("魔法"))
    }

    @Test
    fun promptEngine_budgetIncludesHistory_andTrimsOldest() {
        val inputs = PromptEngine.Inputs(
            systemBase = "基础设定",
            character = character(),
            characterFields = listOf(field("f1", "外貌", "\"银发\"")),
            worldEntries = listOf(entry("e1", "常驻", "很长的世界书内容".repeat(30), always = true)),
            worldStateLines = emptyList(),
            memories = emptyList(),
            relationships = emptyList(),
            sceneText = null,
            knowledgeHits = emptyList(),
            history = (1..10).map { ChatMessage("user", "第${it}条历史消息，内容足够长足够长足够长足够长足够长足够长足够长。") },
            userInstruction = null,
        )
        val built = PromptEngine.build(inputs, budgetTokens = 300)
        assertTrue("总 token 不得超过预算", built.totalTokens <= 300)
        assertTrue(built.truncations.isNotEmpty())
        // 保留的应是较新的历史
        val historyMessages = built.messages.drop(1)
        assertTrue(historyMessages.isEmpty() || historyMessages.last().content.contains("第10条"))
    }

    // ---------------- fakes ----------------

        // ---- W0-03（E-02）：Agent 记忆隔离 ----

    private fun mem(id: String, content: String, scope: String, owner: String?) =
        MemoryEntity(
            id = id, scope = scope, ownerId = owner, conversationId = "conv1", worldId = null,
            factClass = "confirmed", content = content, weight = 1.0, pinned = false, source = "manual",
            createdAt = 1, updatedAt = 1,
        )

    private fun isolationBuilder(memDao: MemoryDao) = RoleplayPromptBuilder(
        FakeCharacterDao(mutableMapOf(), emptyList()),
        FakeWorldDao(emptyList(), emptyList(), emptyList()),
        memDao,
        FakeRelationshipDao(emptyList()),
        FakeKnowledgeDao(emptyList()),
        FakePromptDao(emptyList()),
        clock = { now },
    )

    @Test
    fun agentMemoryScope_filtersByScopes() {
        val builder = isolationBuilder(FakeMemoryDao(listOf(
            mem("mL", "长期记忆甲", "long", null),
            mem("mS", "短期记忆乙", "short", null),
        )))
        val built = builder.buildFor("conv1", "c1", emptyList(), budgetTokens = 5000, memoryScopeJson = """{"scopes":["long"]}""")
        val system = built.messages.first().content
        assertTrue(system.contains("长期记忆甲"))
        assertFalse(system.contains("短期记忆乙"))
    }

    @Test
    fun ownerOnlyStrictIsolation() {
        val builder = isolationBuilder(FakeMemoryDao(listOf(
            mem("mOwn", "甲自己的记忆", "long", "ag1"),
            mem("mOther", "乙的记忆", "long", "ag2"),
            mem("mChar", "角色的记忆", "long", "c1"),
            mem("mPub", "无主公共记忆", "long", null),
        )))
        val built = builder.buildFor("conv1", "c1", emptyList(), budgetTokens = 5000,
            memoryScopeJson = """{"ownerOnly":true}""", agentId = "ag1")
        val system = built.messages.first().content
        assertTrue(system.contains("甲自己的记忆"))
        assertTrue(system.contains("无主公共记忆"))
        assertFalse(system.contains("乙的记忆"))     // 其他 agent 隔离
        assertFalse(system.contains("角色的记忆"))   // 严格态：角色记忆也不给
    }

    @Test
    fun defaultAgentIsolation() {
        val builder = isolationBuilder(FakeMemoryDao(listOf(
            mem("mOwn", "甲自己的记忆", "long", "ag1"),
            mem("mOther", "乙的记忆", "long", "ag2"),
            mem("mChar", "角色的记忆", "long", "c1"),
        )))
        val built = builder.buildFor("conv1", "c1", emptyList(), budgetTokens = 5000,
            memoryScopeJson = "{}", agentId = "ag1")
        val system = built.messages.first().content
        assertTrue(system.contains("甲自己的记忆"))
        assertTrue(system.contains("角色的记忆"))
        assertFalse(system.contains("乙的记忆")) // 默认隔离：其他 agent 仍不可见
    }

private class FakeCharacterDao(
        val characters: MutableMap<String, CharacterEntity> = mutableMapOf(),
        val fields: List<CharacterFieldEntity> = emptyList(),
    ) : CharacterDao {
        override fun upsert(e: CharacterEntity) { characters[e.id] = e }
        override fun update(e: CharacterEntity) { characters[e.id] = e }
        override fun upsertField(e: CharacterFieldEntity) {}
        override fun all(): List<CharacterEntity> = characters.values.toList()
        override fun get(id: String): CharacterEntity? = characters[id]
        override fun fieldsOf(cid: String): List<CharacterFieldEntity> = fields.filter { it.characterId == cid }
        override fun allFields(): List<CharacterFieldEntity> = fields
        override fun deleteField(id: String) {}
        override fun delete(id: String) {}
    }

    private class FakeWorldDao(
        val entries: List<WorldbookEntryEntity> = emptyList(),
        val states: List<WorldStateEntity> = emptyList(),
        val scenes: List<SceneEntity> = emptyList(),
    ) : WorldDao {
        override fun upsertWorld(e: WorldEntity) {}
        override fun updateWorld(e: WorldEntity) {}
        override fun upsertEntry(e: WorldbookEntryEntity) {}
        override fun upsertState(e: WorldStateEntity) {}
        override fun updateState(e: WorldStateEntity) {}
        override fun insertStateHistory(e: WorldStateHistoryEntity) {}
        override fun upsertScene(e: SceneEntity) {}
        override fun upsertEvent(e: EventEntity) {}
        override fun allWorlds(): List<WorldEntity> = emptyList()
        override fun getWorld(id: String): WorldEntity? = null
        override fun enabledEntries(wid: String): List<WorldbookEntryEntity> = entries.filter { it.worldId == wid && it.enabled }
        override fun allEntries(wid: String): List<WorldbookEntryEntity> = entries.filter { it.worldId == wid }
        override fun allEntriesAll(): List<WorldbookEntryEntity> = entries
        override fun getEntry(id: String): WorldbookEntryEntity? = entries.firstOrNull { it.id == id }
        override fun statesOf(wid: String): List<WorldStateEntity> = states.filter { it.worldId == wid }
        override fun allStates(): List<WorldStateEntity> = states
        override fun historyOf(sid: String): List<WorldStateHistoryEntity> = emptyList()
        override fun allStateHistory(): List<WorldStateHistoryEntity> = emptyList()
        override fun scenesOf(wid: String?, cid: String?): List<SceneEntity> = scenes.filter { it.worldId == wid || it.conversationId == cid }
        override fun allScenes(): List<SceneEntity> = scenes
        override fun eventsOf(wid: String?, cid: String?): List<EventEntity> = emptyList()
        override fun allEvents(): List<EventEntity> = emptyList()
        override fun deleteEntry(id: String) {}
        override fun deleteWorld(id: String) {}
        override fun deleteState(id: String) {}
        override fun deleteScene(id: String) {}
        override fun deleteEvent(id: String) {}
    }

    private class FakeMemoryDao(val memories: List<MemoryEntity>) : MemoryDao {
        override fun upsert(e: MemoryEntity) {}
        override fun update(e: MemoryEntity) {}
        override fun insertEvent(e: MemoryEventEntity) {}
        override fun all(): List<MemoryEntity> = memories
        override fun forConversation(cid: String): List<MemoryEntity> = memories.filter { it.conversationId == cid || it.conversationId == null }
        override fun ofOwner(owner: String): List<MemoryEntity> = memories.filter { it.ownerId == owner }
        override fun search(q: String): List<MemoryEntity> = emptyList()
        override fun get(id: String): MemoryEntity? = memories.firstOrNull { it.id == id }
        override fun eventsOf(mid: String): List<MemoryEventEntity> = emptyList()
        override fun allEvents(): List<MemoryEventEntity> = emptyList()
        override fun bySubject(owner: String, subject: String): List<MemoryEntity> = emptyList()
        override fun delete(id: String) {}
    }

    private class FakeRelationshipDao(val rels: List<RelationshipEntity>) : RelationshipDao {
        override fun upsert(e: RelationshipEntity) {}
        override fun update(e: RelationshipEntity) {}
        override fun insertHistory(e: RelationshipHistoryEntity) {}
        override fun of(wid: String?, cid: String?): List<RelationshipEntity> = rels.filter { it.worldId == wid || it.conversationId == cid }
        override fun allRelationships(): List<RelationshipEntity> = rels
        override fun history(rid: String): List<RelationshipHistoryEntity> = emptyList()
        override fun allHistory(): List<RelationshipHistoryEntity> = emptyList()
        override fun get(id: String): RelationshipEntity? = rels.firstOrNull { it.id == id }
        override fun delete(id: String) {}
    }

    private class FakeKnowledgeDao(val files: List<KnowledgeFileEntity>) : KnowledgeDao {
        override fun upsert(e: KnowledgeFileEntity) {}
        override fun allEnabled(): List<KnowledgeFileEntity> = files.filter { it.enabled }
        override fun all(): List<KnowledgeFileEntity> = files
        override fun delete(id: String) {}
    }

    private class FakePromptDao(val presets: List<PromptPresetEntity>) : PromptDao {
        val builds = mutableListOf<PromptBuildEntity>()
        override fun upsertPreset(e: PromptPresetEntity) {}
        override fun allPresets(): List<PromptPresetEntity> = presets
        override fun getPreset(id: String): PromptPresetEntity? = presets.firstOrNull { it.id == id }
        override fun deletePreset(id: String) {}
        override fun insertBuild(e: PromptBuildEntity) { builds += e }
        override fun deleteBuildsOf(cid: String) { builds.removeAll { it.conversationId == cid } }
        override fun latestBuild(cid: String): PromptBuildEntity? = builds.lastOrNull { it.conversationId == cid }
        override fun allBuilds(): List<PromptBuildEntity> = builds
    }
}
