package ai.roleplay.domain.generation

/**
 * A-4 第二步：流式监督器——缓冲/脏检查节流刷新/TTFT/推理耗时/定格。
 *
 * 从 ChatViewModel 流式机制抽出（T-PERF 100ms 节流 + A1-P1-3 推理计时的语义原样内聚）：
 * - 纯同步逻辑，零 Android/协程依赖——flush 节奏由调用方 tick 驱动（VM 的 100ms 循环）；
 * - 线程安全内部加锁（provider 回调线程与 flush tick 线程可能不同，同原 VM synchronized 语义）；
 * - W2 Agent Runtime 按轮复用：每个 agent turn 一个实例。
 *
 * 语义锚点（与原实现逐条对齐，见 StreamSupervisorTest）：
 * - TTFT = start() 到**首个任意**非空 delta（正文或推理）；
 * - 推理耗时 = 首个非空推理 chunk → 首个非空正文 chunk（正文到达即定格）；
 * - 仅推理完成（无正文）由调用方 sealReasoning() 兜底（幂等）。
 */
class StreamSupervisor(
    private val onFlush: (content: String, reasoning: String) -> Unit,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val lock = Any()
    private val bufC = StringBuilder()
    private val bufR = StringBuilder()
    private var dirty = false
    // 哨兵值 -1 = 未发生（时钟值可能为 0，>0 判定不安全）
    private var startedAt = -1L
    private var firstDeltaAt = -1L
    private var reasoningStartAt = -1L
    private var reasoningEndAt: Long? = null

    /** 生成开始：缓冲与全部计时清零（原 reset 点语义）。 */
    fun start() = synchronized(lock) {
        bufC.setLength(0)
        bufR.setLength(0)
        dirty = false
        startedAt = clock()
        firstDeltaAt = -1L
        reasoningStartAt = -1L
        reasoningEndAt = null
    }

    /** chunk 到达（原 streamAccept 语义：任意 delta 记 TTFT；首推理记起点；首正文定格推理耗时）。 */
    fun accept(c: String, r: String) = synchronized(lock) {
        if (c.isEmpty() && r.isEmpty()) return@synchronized
        if (firstDeltaAt < 0) firstDeltaAt = clock()
        if (r.isNotEmpty()) {
            if (reasoningStartAt < 0) reasoningStartAt = clock()
            bufR.append(r)
            dirty = true
        }
        if (c.isNotEmpty()) {
            if (reasoningStartAt >= 0 && reasoningEndAt == null) reasoningEndAt = clock()
            bufC.append(c)
            dirty = true
        }
    }

    /** flush tick：脏时回调最新快照（调用方按节流节奏驱动；非脏不调用——较原无条件刷新少空转）。 */
    fun tick() = synchronized(lock) {
        if (dirty) {
            dirty = false
            onFlush(bufC.toString(), bufR.toString())
        }
    }

    /** 当前快照（不清脏标记）。 */
    fun snapshot(): Pair<String, String> = synchronized(lock) { bufC.toString() to bufR.toString() }

    /** 终止刷新：返回最终快照并清脏（原 stopStreamFlush 语义）。 */
    fun drain(): Pair<String, String> = synchronized(lock) {
        dirty = false
        bufC.toString() to bufR.toString()
    }

    /** 推理耗时（ms；null=推理未定格）。 */
    val reasoningDurationMs: Long?
        get() = synchronized(lock) { reasoningEndAt?.let { it - reasoningStartAt } }

    /** 仅推理完成（无正文）兜底定格；已定格或无推理时幂等无操作。 */
    fun sealReasoning() = synchronized(lock) {
        if (reasoningStartAt >= 0 && reasoningEndAt == null) reasoningEndAt = clock()
    }

    /** TTFT（ms，start→首个 delta；null=尚无 delta）。 */
    val ttftMs: Long?
        get() = synchronized(lock) { if (firstDeltaAt >= 0 && startedAt >= 0) firstDeltaAt - startedAt else null }
}