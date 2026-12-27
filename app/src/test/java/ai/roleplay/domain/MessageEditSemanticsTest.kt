package ai.roleplay.domain

import ai.roleplay.core.model.ConversationMode
import ai.roleplay.core.model.SpeakerType
import ai.roleplay.core.model.VersionSource
import ai.roleplay.domain.context.ContextBuilder
import ai.roleplay.domain.provider.FakeProvider
import ai.roleplay.domain.repo.BranchRow
import ai.roleplay.domain.repo.ConversationRow
import ai.roleplay.domain.repo.InMemoryMessageStore
import ai.roleplay.domain.repo.MessageRow
import ai.roleplay.domain.repo.MessageVersionRow
import ai.roleplay.domain.usecase.BranchUseCase
import ai.roleplay.domain.usecase.EditMessageUseCase
import ai.roleplay.domain.usecase.InsertDeleteUseCase
import ai.roleplay.domain.usecase.RegenerateUseCase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * 任务书 8.9 核心验收测试（T1–T10），对应 docs/message-system.md 第 5 节。
 *
 * 基准历史（任务书示例）：
 *   m1 用户：我住在北京。
 *   m2 AI  ：北京是一个很好的城市。
 *   m3 用户：我喜欢那里的环境。
 *   m4 AI  ：你最喜欢北京的什么地方？
 */
class MessageEditSemanticsTest {

    private lateinit var store: InMemoryMessageStore
    private lateinit var provider: FakeProvider
    private lateinit var ctx: ContextBuilder
    private lateinit var edit: EditMessageUseCase
    private lateinit var regen: RegenerateUseCase
    private lateinit var forks: BranchUseCase
    private lateinit var insertDel: InsertDeleteUseCase

    private val convId = "conv1"
    private val branchId = "branch1"
    private val m1 = "m1"
    private val m2 = "m2"
    private val m3 = "m3"
    private val m4 = "m4"
    private val v1 = "v_m1_1"
    private val v2 = "v_m2_1"
    private val v3 = "v_m3_1"
    private val v4 = "v_m4_1"

    @Before
    fun setup() {
        store = InMemoryMessageStore()
        provider = FakeProvider { req -> "REGEN(" + req.messages.joinToString("|") { it.content } + ")" }
        ctx = ContextBuilder(store)
        edit = EditMessageUseCase(store)
        regen = RegenerateUseCase(store, ctx, provider)
        forks = BranchUseCase(store)
        insertDel = InsertDeleteUseCase(store)

        store.createConversation(ConversationRow(convId, "测试会话", ConversationMode.CHAT, branchId))
        store.createBranch(BranchRow(branchId, convId, "主线", null, null, true))
        addMsg(m1, v1, "我住在北京。", SpeakerType.USER, VersionSource.USER_INPUT)
        addMsg(m2, v2, "北京是一个很好的城市。", SpeakerType.AGENT, VersionSource.AI_GENERATION)
        addMsg(m3, v3, "我喜欢那里的环境。", SpeakerType.USER, VersionSource.USER_INPUT)
        addMsg(m4, v4, "你最喜欢北京的什么地方？", SpeakerType.AGENT, VersionSource.AI_GENERATION)
    }

    private fun addMsg(mid: String, vid: String, content: String, speaker: SpeakerType, source: VersionSource) {
        store.createMessage(MessageRow(mid, convId, if (speaker == SpeakerType.USER) null else "ai-1", speaker))
        store.createVersion(MessageVersionRow(vid, mid, content, source, null))
        store.appendToBranch(branchId, mid, vid)
    }

    /** 当前活跃分支的有效 pin 映射（messageId -> versionId，position 升序）。 */
    private fun pins(): Map<String, String> =
        store.branchMessages(branchId).filter { !it.deleted }
            .sortedBy { it.position }.associate { it.messageId to it.versionId }

    // ---- T1 单条消息编辑：只改目标消息 ----
    @Test
    fun t1_singleMessageEdit_isolatesOthers() {
        val pinsBefore = pins()
        val newV = edit.saveEdit(convId, m1, "我住在上海。")

        // 仅 m1 产生新版本；其余消息版本数不变
        assertEquals(2, store.versionsOf(m1).size)
        assertEquals(1, store.versionsOf(m2).size)
        assertEquals(1, store.versionsOf(m3).size)
        assertEquals(1, store.versionsOf(m4).size)

        // 旧版本内容保留
        assertEquals("我住在北京。", store.getVersion(v1)!!.content)

        // pin：仅 m1 变化
        val pinsAfter = pins()
        assertEquals(newV.id, pinsAfter[m1])
        assertEquals(pinsBefore[m2], pinsAfter[m2])
        assertEquals(pinsBefore[m3], pinsAfter[m3])
        assertEquals(pinsBefore[m4], pinsAfter[m4])

        // 其余消息内容逐字不变
        assertEquals("北京是一个很好的城市。", store.getVersion(pinsAfter[m2]!!)!!.content)
        assertEquals("我喜欢那里的环境。", store.getVersion(pinsAfter[m3]!!)!!.content)
        assertEquals("你最喜欢北京的什么地方？", store.getVersion(pinsAfter[m4]!!)!!.content)

        // 消息实体数量不变
        assertEquals(4, store.allMessages().size)
    }

    // ---- T2 局部内容编辑：只改一个词，其余原样 ----
    @Test
    fun t2_partialWordEdit_preservesRest() {
        edit.saveEdit(convId, m3, "我喜欢那里的气候。") // 仅「环境」→「气候」

        val p = pins()
        assertEquals("我喜欢那里的气候。", store.getVersion(p[m3]!!)!!.content)
        assertEquals("我住在北京。", store.getVersion(p[m1]!!)!!.content)
        assertEquals("北京是一个很好的城市。", store.getVersion(p[m2]!!)!!.content)
        assertEquals("你最喜欢北京的什么地方？", store.getVersion(p[m4]!!)!!.content)
        assertEquals(1, store.versionsOf(m1).size)
        assertEquals(1, store.versionsOf(m2).size)
        assertEquals(1, store.versionsOf(m4).size)
    }

    // ---- T3 上下文同步：后续请求使用修改后版本 ----
    @Test
    fun t3_contextUsesEditedVersion() {
        edit.saveEdit(convId, m1, "我住在上海。")

        val ctxMsgs = ctx.buildRequestMessages(convId)
        assertEquals("我住在上海。", ctxMsgs[0].content)
        assertTrue("旧内容不得再进入上下文", ctxMsgs.none { it.content == "我住在北京。" })
        // 后续消息原样保留，不被自动改写
        assertEquals("北京是一个很好的城市。", ctxMsgs[1].content)
        assertEquals("我喜欢那里的环境。", ctxMsgs[2].content)
        assertEquals("你最喜欢北京的什么地方？", ctxMsgs[3].content)
        assertEquals(listOf("user", "assistant", "user", "assistant"), ctxMsgs.map { it.role })
    }

    // ---- T4 不自动调用模型 ----
    @Test
    fun t4_editInsertDeleteSwitch_neverCallsModel() {
        edit.saveEdit(convId, m1, "我住在上海。")
        insertDel.insertUserMessage(convId, 5, "追加一条")
        insertDel.delete(convId, m2)
        insertDel.undoDelete(convId, m2)
        insertDel.switchVersion(convId, m4, v4)
        assertEquals("仅保存编辑与数据操作不得触发模型调用", 0, provider.callCount)
    }

    // ---- T5 重新生成隔离：只动目标消息 ----
    @Test
    fun t5_regenerateIsolatesTarget() {
        val pinsBefore = pins()
        val newV = regen.regenerate(convId, m4)

        assertEquals(1, provider.callCount)
        val reqMsgs = provider.requests[0].messages
        assertEquals(3, reqMsgs.size) // 目标之前的 m1..m3
        assertEquals("我住在北京。", reqMsgs[0].content)

        // 旧版本保留
        assertEquals(2, store.versionsOf(m4).size)
        assertEquals("你最喜欢北京的什么地方？", store.getVersion(v4)!!.content)

        // 仅 m4 的 pin 变化
        val pinsAfter = pins()
        assertEquals(newV.id, pinsAfter[m4])
        assertEquals(pinsBefore[m1], pinsAfter[m1])
        assertEquals(pinsBefore[m2], pinsAfter[m2])
        assertEquals(pinsBefore[m3], pinsAfter[m3])
    }

    // ---- T6 分支保护：新分支编辑不影响原分支 ----
    @Test
    fun t6_forkProtectsOriginalBranch() {
        val origPins = pins()
        val newBranch = forks.forkFrom(convId, m1, "上海分支")
        assertNotEquals(branchId, newBranch.id)

        // 新分支只含分叉点及之前（m1）
        val newRows = store.branchMessages(newBranch.id)
        assertEquals(1, newRows.size)
        assertEquals(m1, newRows[0].messageId)
        assertEquals(newBranch.id, store.getConversation(convId)!!.activeBranchId)

        // 在新分支上编辑 m1
        edit.saveEdit(convId, m1, "我住在广州。")

        // 原分支完整保留：pin 仍指向旧版本，内容仍是北京
        val origRows = store.branchMessages(branchId).filter { !it.deleted }.sortedBy { it.position }
        assertEquals(4, origRows.size)
        assertEquals(origPins[m1], origRows.first { it.messageId == m1 }.versionId)
        assertEquals(origPins[m2], origRows.first { it.messageId == m2 }.versionId)
        assertEquals("我住在北京。", store.getVersion(origRows.first { it.messageId == m1 }.versionId)!!.content)

        // 新分支使用编辑后的内容
        assertEquals("我住在广州。", store.getVersion(pinsOf(newBranch.id)[m1]!!)!!.content)
    }

    private fun pinsOf(branchId: String): Map<String, String> =
        store.branchMessages(branchId).filter { !it.deleted }
            .sortedBy { it.position }.associate { it.messageId to it.versionId }

    // ---- T7 插入不触发模型，后续生成使用新上下文 ----
    @Test
    fun t7_insertDoesNotTriggerModel_andUpdatesContext() {
        store.createMessage(MessageRow("m5", convId, null, SpeakerType.USER))
        store.createVersion(MessageVersionRow("v_m5_1", "m5", "等等，先说这个。", VersionSource.INSERT, null))
        insertDel.insert(convId, 2, "m5", "v_m5_1")

        assertEquals(0, provider.callCount)
        val rows = store.branchMessages(branchId).filter { !it.deleted }
        assertEquals(listOf(m1, "m5", m2, m3, m4), rows.sortedBy { it.position }.map { it.messageId })

        val ctxMsgs = ctx.buildRequestMessages(convId)
        assertEquals("等等，先说这个。", ctxMsgs[1].content)

        // 后续重新生成使用含新消息的上下文
        regen.regenerate(convId, m4)
        assertEquals(4, provider.requests[0].messages.size)
        assertEquals("等等，先说这个。", provider.requests[0].messages[1].content)
    }

    // ---- T8 删除为软删且可撤销 ----
    @Test
    fun t8_deleteIsSoftAndUndoable() {
        val before = ctx.buildRequestMessages(convId).map { it.content }

        insertDel.delete(convId, m2)
        val afterDelete = ctx.buildRequestMessages(convId).map { it.content }
        assertEquals(3, afterDelete.size)
        assertFalse(afterDelete.contains("北京是一个很好的城市。"))
        // 软删：行仍存在
        assertTrue(store.branchMessages(branchId, includeDeleted = true).any { it.messageId == m2 && it.deleted })

        insertDel.undoDelete(convId, m2)
        assertEquals(before, ctx.buildRequestMessages(convId).map { it.content })
    }

    // ---- T9 版本切换：全部版本保留 ----
    @Test
    fun t9_versionSwitchKeepsAllVersions() {
        regen.regenerate(convId, m4) // 产生新版本
        val all = store.versionsOf(m4)
        assertEquals(2, all.size)
        val oldV = all.first { it.id == v4 }
        val newV = all.first { it.id != v4 }

        insertDel.switchVersion(convId, m4, oldV.id)
        assertEquals("你最喜欢北京的什么地方？", ctx.buildRequestMessages(convId).last().content)
        assertEquals(2, store.versionsOf(m4).size) // 旧版本仍在

        insertDel.switchVersion(convId, m4, newV.id)
        assertEquals(newV.content, ctx.buildRequestMessages(convId).last().content)
    }

    // ---- T10 编辑不触碰其他实体（会话/分支/消息/记忆） ----
    @Test
    fun t10_editDoesNotTouchOtherEntities() {
        val convBefore = store.getConversation(convId)
        val branchBefore = store.getBranch(branchId)
        val versionsBefore = store.allVersions().size

        edit.saveEdit(convId, m1, "我住在上海。")

        assertEquals(convBefore, store.getConversation(convId))
        assertEquals(branchBefore, store.getBranch(branchId))
        assertEquals(4, store.allMessages().size)
        assertEquals(1, store.allBranches().size)
        // 唯一变化：+1 版本、1 个 pin（版本数 +1）
        assertEquals(versionsBefore + 1, store.allVersions().size)
    }
}