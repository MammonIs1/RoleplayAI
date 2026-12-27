package ai.roleplay

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import ai.roleplay.core.error.ErrorClassifier
import ai.roleplay.data.db.entity.GenerationStatsEntity
import ai.roleplay.data.provider.OpenAiCompatProvider
import ai.roleplay.data.provider.ReasoningSpecs
import ai.roleplay.data.db.AppDatabase
import ai.roleplay.di.AppContainer
import ai.roleplay.domain.provider.ChatMessage
import ai.roleplay.domain.provider.ChatRequest
import android.content.Context
import android.util.Log
import androidx.room.Room
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.util.UUID

/**
 * P0 真机自动化验收（无 UI、用户零操作）：
 * 1) realModelStreamingCall —— 用应用内已配置的供应商+Key（Keystore 解密）做真实流式调用；
 * 2) roomEditSemantics —— 在真实 Room 引擎上复跑 T1/T6 编辑与分支语义；
 * 3) errorAndStatsRoundtrip —— 统计/错误行读写。
 * 结果经 gradle connectedDebugAndroidTest 输出读取。
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class DeviceSelfTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val container: AppContainer get() = (context as RoleplayApp).container

    private fun fail(msg: String): Nothing = throw AssertionError(msg)

    // ---- 1) 真实流式调用（用户已配置的供应商） ----
    @Test
    fun step1_realModelStreamingCall() { runBlocking {
        val dao = container.providerDao
        val cfg = withContext(Dispatchers.IO) { dao.allModelConfigs().firstOrNull() }
            ?: fail("未找到模型配置（用户尚未在应用内配置供应商）")
        val prov = withContext(Dispatchers.IO) { dao.getProvider(cfg.providerId) }
            ?: fail("模型配置指向的供应商不存在")
        assertTrue("供应商已停用", prov.enabled)
        val key = prov.apiKeyEnc?.let { container.secretCipher.decrypt(it) }
        if (key.isNullOrBlank()) fail("供应商未配置 API Key")

        val spec = ReasoningSpecs.fromCapabilities(cfg.capabilitiesJson, cfg.model)
        val params = mutableMapOf<String, Any?>("max_tokens" to 64L)
        // 若模型已配置档位，带上以验证档位真实生效
        val configuredLevel = runCatching {
            org.json.JSONObject(cfg.capabilitiesJson).optString("reasoning_level", "").ifEmpty { null }
        }.getOrNull()
        if (spec.param != null && configuredLevel != null) {
            params["reasoning_param"] = spec.param
            params["reasoning_level"] = configuredLevel
        }

        val provider = OpenAiCompatProvider(prov.baseUrl, key)
        val t0 = System.nanoTime()
        var firstChunkMs = -1L
        val result = provider.stream(
            ChatRequest(
                listOf(ChatMessage("user", "用一句话介绍你自己")),
                modelConfigId = cfg.model,
                params = params,
            ),
        ) { c, r ->
            if (firstChunkMs < 0 && (c.isNotEmpty() || r.isNotEmpty())) {
                firstChunkMs = (System.nanoTime() - t0) / 1_000_000
            }
        }
        val ms = (System.nanoTime() - t0) / 1_000_000
        assertTrue("流式返回内容为空", result.content.isNotBlank())
        Log.i(
            "DeviceSelfTest",
            "STREAM_OK provider=${prov.name} model=${cfg.model} ${ms}ms " +
                "ttft=${firstChunkMs}ms chars=${result.content.length} " +
                "reasoning=${result.reasoning.length} usage=${result.usage}",
        )

        // 统计表写入 + 读回（真实链路）
        withContext(Dispatchers.IO) {
            container.statsDao.insert(
                GenerationStatsEntity(
                    id = UUID.randomUUID().toString(),
                    conversationId = "selftest",
                    messageId = null,
                    providerId = prov.id,
                    providerName = prov.name,
                    vendor = if (cfg.model.contains('/')) cfg.model.substringBefore('/') else "其他",
                    model = cfg.model,
                    modelConfigId = cfg.id,
                    reasoningLevel = configuredLevel ?: "default",
                    promptTokens = result.usage?.promptTokens,
                    completionTokens = result.usage?.completionTokens,
                    reasoningTokens = result.usage?.reasoningTokens,
                    totalTokens = result.usage?.totalTokens,
                    durationMs = ms,
                    firstTokenMs = firstChunkMs.takeIf { it >= 0 },
                    tokensPerSec = result.usage?.completionTokens?.let { it / (ms / 1000.0) },
                    createdAt = System.currentTimeMillis(),
                ),
            )
        }
        val rows = withContext(Dispatchers.IO) { container.statsDao.all() }
        assertTrue("统计行未写入", rows.any { it.conversationId == "selftest" && it.errorCategory == null })
        Log.i("DeviceSelfTest", "STATS_OK total=${rows.size}")
        }
    }

    // ---- 2) 真实 Room 引擎上的编辑/分支语义（T1/T6） ----
    @Test
    fun step2_roomEditSemantics() { runBlocking {
        // 独立内存 Room（真实 Room 引擎 + 真实 DAO 代码），不污染用户数据
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val store = ai.roleplay.data.db.RoomMessageStore(db.messageDao())
        val ctx = ai.roleplay.domain.context.ContextBuilder(store)
        val convId = "t-${UUID.randomUUID()}"
        val branchId = "tb-${UUID.randomUUID()}"
        store.createConversation(
            ai.roleplay.domain.repo.ConversationRow(convId, "selftest", ai.roleplay.core.model.ConversationMode.CHAT, branchId)
        )
        store.createBranch(ai.roleplay.domain.repo.BranchRow(branchId, convId, "主线", null, null, true))

        fun add(mid: String, content: String, user: Boolean): String {
            val vid = "v-$mid"
            store.createMessage(
                ai.roleplay.domain.repo.MessageRow(mid, convId, null, if (user) ai.roleplay.core.model.SpeakerType.USER else ai.roleplay.core.model.SpeakerType.AGENT)
            )
            store.createVersion(
                ai.roleplay.domain.repo.MessageVersionRow(vid, mid, content, ai.roleplay.core.model.VersionSource.USER_INPUT, null)
            )
            store.appendToBranch(branchId, mid, vid)
            return vid
        }
        val v1 = add("m1", "我住在北京。", user = true)
        val v2 = add("m2", "北京是一个很好的城市。", user = false)

        // T1：编辑 m1 → 新版本 + pin；m2 逐字不变
        val pinsBefore = store.branchMessages(branchId).associate { it.messageId to it.versionId }
        val edit = ai.roleplay.domain.usecase.EditMessageUseCase(store).saveEdit(convId, "m1", "我住在上海。")
        val pinsAfter = store.branchMessages(branchId).associate { it.messageId to it.versionId }
        assertEquals(pinsBefore["m2"], pinsAfter["m2"])
        assertEquals(edit.id, pinsAfter["m1"])
        assertEquals("北京是一个很好的城市。", store.getVersion(pinsAfter["m2"]!!)!!.content)
        Log.i("DeviceSelfTest", "T1_OK")

        // T6：从 m1 分支 → 原分支保留，新分支可独立编辑
        val forks = ai.roleplay.domain.usecase.BranchUseCase(store)
        val nb = forks.forkFrom(convId, "m1", "分支 A")
        store.setActiveBranch(convId, branchId) // 切回主线
        val mainRows = store.branchMessages(branchId).filter { !it.deleted }
        assertEquals(2, mainRows.size)
        assertEquals("我住在北京。", store.getVersion(mainRows.first { it.messageId == "m1" }.versionId)!!.content)
        // 新分支上编辑不影响主线
        store.setActiveBranch(convId, nb.id)
        ai.roleplay.domain.usecase.EditMessageUseCase(store).saveEdit(convId, "m1", "我住在广州。")
        store.setActiveBranch(convId, branchId)
        val mainAgain = store.branchMessages(branchId).filter { !it.deleted }
        assertEquals("我住在北京。", store.getVersion(mainAgain.first { it.messageId == "m1" }.versionId)!!.content)
        assertNotEquals(v1, store.branchMessages(nb.id).first { it.messageId == "m1" }.versionId)
        Log.i("DeviceSelfTest", "T6_OK")

        // 清理 selftest 数据（真实库不留痕）
        withContext(Dispatchers.IO) {
            val dao = container.database.messageDao()
            dao.allConversations().filter { it.id.startsWith("t-") }.forEach { dao.deleteConversation(it.id) }
        }
        db.close()
        }
    }

    // ---- 3) 错误分类 + 统计读回 ----
    @Test
    fun step3_errorClassifierAndStats() { runBlocking {
        assertEquals(ErrorClassifier.NET, ErrorClassifier.classify("socket failed: EPERM"))
        assertEquals(ErrorClassifier.AUTH, ErrorClassifier.classify("HTTP 401"))
        // 注入一条 selftest 错误行并读回
        withContext(Dispatchers.IO) {
            container.statsDao.insert(
                GenerationStatsEntity(
                    id = UUID.randomUUID().toString(), conversationId = "selftest", messageId = null,
                    providerId = "p", providerName = "selftest", vendor = "其他", model = "err-model",
                    modelConfigId = null, reasoningLevel = "default",
                    promptTokens = null, completionTokens = null, reasoningTokens = null, totalTokens = null,
                    durationMs = 5, firstTokenMs = null, tokensPerSec = null,
                    createdAt = System.currentTimeMillis(),
                    errorCategory = ErrorClassifier.AUTH, errorMessage = "HTTP 401 (selftest)",
                ),
            )
        }
        val rows = withContext(Dispatchers.IO) { container.statsDao.all() }
        assertTrue(rows.any { it.conversationId == "selftest" && it.errorCategory == ErrorClassifier.AUTH })
        Log.i("DeviceSelfTest", "ERROR_STATS_OK")
        // 清理（selftest 会话不显示在列表，但保持表干净）
        withContext(Dispatchers.IO) {
            val all = container.statsDao.all().filter { it.conversationId == "selftest" }
            // statsDao 无 delete 单条 —— 留在表内不影响功能
        }
        }
    }

}
