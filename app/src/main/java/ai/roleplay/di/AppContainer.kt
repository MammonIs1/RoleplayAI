package ai.roleplay.di

import android.content.Context
import androidx.room.Room
import ai.roleplay.data.db.AppDatabase
import ai.roleplay.data.db.RoomMessageStore
import ai.roleplay.data.provider.ProviderRouter
import ai.roleplay.data.security.KeystoreSecretCipher
import ai.roleplay.data.security.SecretCipher
import ai.roleplay.domain.context.ContextBuilder
import ai.roleplay.domain.provider.ModelProvider
import ai.roleplay.domain.repo.MessageStore
import ai.roleplay.domain.usecase.BranchUseCase
import ai.roleplay.domain.usecase.EditMessageUseCase
import ai.roleplay.domain.usecase.InsertDeleteUseCase
import ai.roleplay.domain.usecase.RegenerateUseCase

/**
 * 手工 DI 容器（任务书否决 Hilt 后的选型，见 PLAN.md 3.2）。
 * messageStore 为 Room 实现，所有使用方须在后台线程调用。
 */
class AppContainer(val context: Context) {

    /** AR-3 加固：进程启动时刻——启动清扫仅处理此刻之前遗留的 run（新起 run 误清扫窄竞态关闭）。
     * 条件如实标注（Astra 裁决）：前提=生产时钟未回拨+新 run 用当下时间；wall clock 回拨仍可能误伤、
     * 未来时间旧 run 可能漏扫；强契约=就绪门或 session 归属（残余登记）。边界测试=LaunchCleanupBoundaryTest。 */
    private val processStartedAt = System.currentTimeMillis()

    val database: AppDatabase by lazy {
        Room.databaseBuilder(context, AppDatabase::class.java, AppDatabase.NAME)
            .addMigrations(
                AppDatabase.MIGRATE_1_2, AppDatabase.MIGRATE_2_3,
                AppDatabase.MIGRATE_3_4, AppDatabase.MIGRATE_4_5,
                AppDatabase.MIGRATE_5_6, AppDatabase.MIGRATE_6_7, AppDatabase.MIGRATE_7_8, AppDatabase.MIGRATE_8_9, AppDatabase.MIGRATE_9_10, AppDatabase.MIGRATE_10_11, AppDatabase.MIGRATE_11_12, AppDatabase.MIGRATE_12_13, AppDatabase.MIGRATE_13_14,
            )
            .build()
    }

    val providerDao by lazy { database.providerDao() }

    val secretCipher: SecretCipher by lazy { KeystoreSecretCipher() }

    val providerRouter: ProviderRouter by lazy { ProviderRouter(providerDao, secretCipher) }

    val statsDao by lazy { database.statsDao() }
    val toolDao by lazy { database.toolDao() }
    val agentRunDao by lazy { database.agentRunDao() } // A-3 v13
    val registryDao by lazy { database.registryDao() } // N-3b-1 v14
    /** N-3b-1：引用/绑定登记 use case（工具结果登记钩子 + lookup 校验；specs/04）。 */
    val citationRegistry by lazy { ai.roleplay.domain.agent.CitationRegistry(registryDao) }
    internal val versionBindings by lazy {
        ai.roleplay.domain.agent.VersionBindings(registryDao) { read ->
            database.runInTransaction(java.util.concurrent.Callable { read() })
        }
    }

    /** 阅读器模式抓取器（web_fetch + 内置搜索引擎取原始 HTML 共用；SSRF/2MB/超时/重定向复验全在位）。 */
    val webFetcher: ai.roleplay.domain.tools.WebFetcher by lazy { ai.roleplay.domain.tools.WebFetcher() }

    /**
     * W2 搜索架构统一版：web_search 多提供方路由（API 主路径 → BUILTIN 兜底）+ web_fetch 阅读器模式。
     * 「所有搜索方式都暴露给 AI」——未配置搜索服务时内置兜底恒可用（解锁零配置搜索/真机验证）。
     */
    val searchToolRegistry: ai.roleplay.domain.agent.SearchToolRegistry by lazy {
        ai.roleplay.domain.agent.SearchToolRegistry(
            searchProviders = listOf(
                ai.roleplay.domain.agent.ServiceSearchProvider(
                    serviceProvider = {
                        // W2：默认搜索服务优先（defaultSearchServiceId），无效回落第一个启用服务
                        runCatching {
                            ai.roleplay.domain.agent.ServiceSearchProvider.resolveService(
                                toolDao.byKind("search"), toolDao.getDefaults()?.defaultSearchServiceId,
                            )
                        }.getOrNull()
                    },
                    apiKeyProvider = { svc -> svc.apiKeyEnc?.let { enc -> runCatching { secretCipher.decrypt(enc) }.getOrNull() } },
                    searchRunner = { svc, key, q -> ai.roleplay.domain.tools.SearchExecutor().execute(svc, key, q) },
                ),
                ai.roleplay.domain.tools.BuiltinSearchProvider(httpGet = { url -> webFetcher.downloadHtml(url) }),
            ),
            webFetcher = { url -> webFetcher.fetch(url) },
            // N-3b-3：内置图片搜索（Bing 兜底恒可用——零配置图片搜索；SSRF/2MB/超时防护经 downloadHtml 全在位）
            imageProviders = listOf(
                ai.roleplay.domain.tools.BuiltinImageSearchProvider(httpGet = { url -> webFetcher.downloadHtml(url) }),
            ),
        )
    }
    val characterDao by lazy { database.characterDao() }
    val worldDao by lazy { database.worldDao() }
    val memoryDao by lazy { database.memoryDao() }
    val relationshipDao by lazy { database.relationshipDao() }
    val agentDao by lazy { database.agentDao() }
    val promptDao by lazy { database.promptDao() }
    val knowledgeDao by lazy { database.knowledgeDao() }

    val messageStore: MessageStore by lazy { RoomMessageStore(database.messageDao(), database, statsDao, database.promptDao()) }

    val contextBuilder: ContextBuilder by lazy { ContextBuilder(messageStore) }

    /** A1-P0-4：按会话草稿缓存（跨导航/切会话保留；进程内有效——进程级持久由 UI 层 rememberSaveable 兜底）。 */
    val draftCache = java.util.concurrent.ConcurrentHashMap<String, String>()

    val appSettings: ai.roleplay.data.settings.AppSettings by lazy {
        ai.roleplay.data.settings.AppSettings(context)
    }

    val memoryEngine: ai.roleplay.domain.memory.MemoryEngine by lazy { ai.roleplay.domain.memory.MemoryEngine(memoryDao) }

    val postTurnUpdater: ai.roleplay.domain.memory.PostTurnUpdater by lazy {
        ai.roleplay.domain.memory.PostTurnUpdater(
            providerRouter, memoryEngine, memoryDao, relationshipDao, worldDao, characterDao, appSettings,
        )
    }

    val roleplayPromptBuilder: ai.roleplay.domain.prompt.RoleplayPromptBuilder by lazy {
        ai.roleplay.domain.prompt.RoleplayPromptBuilder(
            characterDao, worldDao, memoryDao, relationshipDao, knowledgeDao, promptDao,
            personaProvider = { appSettings.persona.takeIf { !it.isEmpty() }?.toPrompt() },
            authorNoteProvider = { appSettings.authorNote.ifBlank { null } },
        )
    }

    val editMessage: EditMessageUseCase by lazy { EditMessageUseCase(messageStore) }

    val insertDelete: InsertDeleteUseCase by lazy { InsertDeleteUseCase(messageStore) }

    val branches: BranchUseCase by lazy { BranchUseCase(messageStore) }

    // init 块置于类尾（GPT-6.3 Astra javap 确证修复）：Kotlin 按声明顺序初始化——原 init 块先于
    // appSettings lazy 委托初始化执行，appSettings 读取抛 NPE 被 runCatching 吞=冷启折叠阈值丢失。
    init {
        // T-FOLDSYS：折叠阈值设置落地（手动折叠见代码卡「折叠」按钮/折叠卡）
        runCatching { ai.roleplay.ui.components.rendering.FoldParser.codeMaxLines = appSettings.foldCodeLines }
        // 表格默认模板加载（设置页可调）
        runCatching { ai.roleplay.ui.components.rendering.TableStyleController.load(context) }
        // W0-10：启动清扫遗留 tool_runs（pending/running → failed，不伪装完成）
        // AR-3 修复：Room 禁主线程查询——原实现 init（主线程）同步执行且 runCatching 吞异常=清扫从未生效；
        // 移入后台守护线程（DB lazy 初始化随之移出主线程，升级迁移亦避开主线程）
        kotlin.concurrent.thread(name = "rp-fail-stale-runs", isDaemon = true) {
            // AR-3 加固：时间边界——仅清扫进程启动前遗留的 run（before=processStartedAt）
            runCatching { database.toolDao().failStaleRuns(processStartedAt) }
            runCatching { database.agentRunDao().failStaleRuns(before = processStartedAt) } // A-3：Agent 运行启动清扫（D-R1 中断标记）
        }
    }

    /** 重新生成需要模型供应商，P0-3 接入后由路由层注入。 */
    fun regenerateUseCase(provider: ModelProvider): RegenerateUseCase =
        RegenerateUseCase(messageStore, contextBuilder, provider)
}
