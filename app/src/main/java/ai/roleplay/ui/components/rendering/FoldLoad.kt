package ai.roleplay.ui.components.rendering

import ai.roleplay.domain.rendering.JsxBlock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

// 所有消息共享并行上限，不给列表中的每个气泡各建线程池。
@OptIn(ExperimentalCoroutinesApi::class)
private val foldWorkers = Dispatchers.Default.limitedParallelism(2)

/** 加载期间只显示本次输入的普通 Text。长消息保留首尾和正在增长的末尾，不切开代理对或 CRLF。 */
internal fun pendingText(content: String): String {
    val side = 1024
    if (content.length <= 2 * side) return content
    fun insidePair(i: Int): Boolean =
        (content[i - 1].isHighSurrogate() && content[i].isLowSurrogate()) ||
            (content[i - 1] == '\r' && content[i] == '\n')
    val end = if (insidePair(side)) side - 1 else side
    val start = (content.length - side).let { if (insidePair(it)) it + 1 else it }
    return content.substring(0, end) + "\n… 正在排版 …\n" + content.substring(start)
}

internal sealed interface FoldPage {
    class Loading(val text: String) : FoldPage
    class Ready(
        val segments: List<FoldParser.Segment>,
        val literals: Map<JsxBlock.Literal, SourcePages>,
        val mayHaveRefs: Boolean,
    ) : FoldPage
    class Failed(val pages: SourcePages) : FoldPage
}

/**
 * 一次组合内的请求有独立结果槽。A→B→A、移出再进入也不复用旧槽，旧工作即使晚到也不能发布给新消息。
 * 后台只处理字符串和阈值；没有 MessageScope、别名、表单或引用查找器。返回调用线程后才写状态。
 */
internal class FoldLoad(private val content: String, private val seed: String, private val maxCodeLines: Int) {
    var page by mutableStateOf<FoldPage>(FoldPage.Loading(pendingText(content)))
        private set

    suspend fun load(
        dispatcher: CoroutineDispatcher = foldWorkers,
        parse: (String, String, Int, () -> Unit) -> List<FoldParser.Segment> = FoldParser::parse,
    ) {
        val result = withContext(dispatcher) {
            val jobContext = currentCoroutineContext()
            val checkpoint = { jobContext.ensureActive() }
            try {
                val segments = parse(content, seed, maxCodeLines, checkpoint)
                val literals = mutableMapOf<JsxBlock.Literal, SourcePages>()
                var mayHaveRefs = false
                for (segment in segments) {
                    checkpoint()
                    if (!mayHaveRefs && "[ref:" in segment.sourceMarkdown) mayHaveRefs = true
                    val literal = segment.jsx as? JsxBlock.Literal ?: continue
                    literals[literal] = SourcePages(segment.rawText, checkpoint)
                }
                FoldPage.Ready(segments, literals, mayHaveRefs)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                // 不泄露消息或异常文本；无法确认分段边界时，整条消息只能看原文。
                checkpoint()
                FoldPage.Failed(SourcePages(content, checkpoint))
            }
        }
        currentCoroutineContext().ensureActive()
        page = result
    }
}

@Composable
internal fun rememberFoldPage(content: String, seed: String): FoldPage {
    val threshold = FoldParser.codeMaxLines
    val request = remember(seed, content, threshold) { FoldLoad(content, seed, threshold) }
    LaunchedEffect(request) { request.load() }
    return request.page
}
