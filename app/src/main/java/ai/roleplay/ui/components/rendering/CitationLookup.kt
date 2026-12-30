package ai.roleplay.ui.components.rendering

import ai.roleplay.data.db.entity.CitationEntity

/**
 * AR-2 残余（Astra 02 报告 §② 裁决）：引用查询三态重设计——Loading/Found/Missing/Failed 区分。
 *
 * 原实现缺口（如实登记）：①缓存加载期间 lookup 返回 null → 渲染「引用不存在」错误态=假缺失；
 * ②查询失败被 runCatching 吞 → 用户不可见失败与缺失同态；③刷新仅 text 非空轮触发；④分页旧页 ref 不补齐。
 * 本文件=纯类型+纯函数（零 Compose 依赖——生产胶水可测，Astra §⑤ 四层测试①）。
 */
sealed class CitationUiState {
    /** 未加载/加载中（渲染侧=加载进行态，非缺失）。 */
    object NotLoaded : CitationUiState()

    /** 加载成功（id → 登记实体；整表不可变快照交换——Compose 订阅触发重组）。
     *  failedIds：补拉失败的 id（GPT-6.3 Astra 裁决：补拉失败须 per-id Failed，不得误报 Missing）。 */
    data class Loaded(
        val citations: Map<String, CitationEntity>,
        val failedIds: Set<String> = emptySet(),
    ) : CitationUiState()

    /** 查询失败（诚实失败态——不与缺失混同；reason 用户可见）。 */
    data class LoadFailed(val reason: String) : CitationUiState()
}

/** 单 ref 查询结果四态。 */
sealed class CitationOutcome {
    /** 缓存未就绪（加载中）——渲染侧诚实占位，不判缺失。 */
    object Loading : CitationOutcome()

    /** 登记存在（有效态——PART 12 校验通过）。 */
    data class Found(val entity: CitationEntity) : CitationOutcome()

    /** 查询成功但无登记（诚实缺失态——PART 12「不得编造引用 ID」）。 */
    object Missing : CitationOutcome()

    /** 查询失败（诚实失败态——与缺失区分，reason 可见）。 */
    data class Failed(val reason: String) : CitationOutcome()
}

/** 纯解析：状态 + id → 结果（单测接缝——Astra §⑤ 生产适配纯测试）。
 *  补拉失败 id（failedIds）→ Failed（不与 Missing 混同——GPT-6.3 Astra 03 报告③）。 */
fun resolveCitation(state: CitationUiState, id: String): CitationOutcome = when (state) {
    is CitationUiState.NotLoaded -> CitationOutcome.Loading
    is CitationUiState.LoadFailed -> CitationOutcome.Failed(state.reason)
    is CitationUiState.Loaded -> state.citations[id]?.let { CitationOutcome.Found(it) }
        ?: if (id in state.failedIds) CitationOutcome.Failed("引用补拉失败") else CitationOutcome.Missing
}

/** ref 字面提取——分页/首页补齐用。
 *  GPT-6.3 Astra 03 报告③实测证据：渲染器消费 JSX `ref="…"` **属性形态**（消息内容实际形态），
 *  工具结果内嵌为 `[ref:…]` 形态——双形态均提取（原仅 bracket 形态=消息内提取恒空，补齐失效）。 */
object CitationRefs {
    private val attrRefRegex = Regex("ref=\"([^\"]+)\"")
    private val bracketRefRegex = Regex("\\[ref:([^\\]\\s]+)\\]")

    fun extract(contents: Iterable<String>): Set<String> =
        contents.flatMap { c ->
            attrRefRegex.findAll(c).map { m -> m.groupValues[1] } +
                bracketRefRegex.findAll(c).map { m -> m.groupValues[1] }
        }.toSet()
}